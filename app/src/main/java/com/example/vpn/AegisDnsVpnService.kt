package com.example.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.util.Log
import com.example.MainActivity
import com.example.data.local.db.AegisDatabase
import com.example.data.local.prefs.AegisPreferencesDataSource
import com.example.data.repository.RoomAuditRepository
import com.example.data.repository.RoomRuleRepository
import com.example.domain.model.AuditEvent
import com.example.domain.model.AuditReason
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.SocketTimeoutException

/**
 * Filters standard IPv4 UDP DNS queries (port 53) through Room rules.
 * Permitted DNS requests are forwarded through a protected upstream socket.
 * DNS-over-TCP, IPv6 DNS, DoH, DoT and direct-IP traffic are not inspected.
 */
class AegisDnsVpnService : VpnService() {

    private var vpnInterface: ParcelFileDescriptor? = null
    private var tunnelJob: Job? = null
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val database by lazy { AegisDatabase.getInstance(applicationContext) }
    private val ruleRepository by lazy { RoomRuleRepository(database.dnsRuleDao()) }
    private val auditRepository by lazy {
        RoomAuditRepository(database.auditEventDao(), database.focusSessionDao())
    }
    private val preferencesDataSource by lazy { AegisPreferencesDataSource(applicationContext) }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopVpnTunnel()
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_START -> startVpnTunnel()
        }
        return START_STICKY
    }

    private fun startVpnTunnel() {
        if (vpnInterface != null) return
        try {
            startForeground(NOTIFICATION_ID, buildNotification())
            val established = Builder()
                .setSession("AegisLens Local DNS Guard")
                .addAddress(VPN_GATEWAY, 32)
                .addDnsServer(VPN_DNS_SERVER)
                .addRoute(VPN_DNS_SERVER, 32)
                .setMtu(1500)
                .setBlocking(true)
                .establish()

            if (established == null) {
                Log.e(TAG, "Android did not establish the VPN interface.")
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return
            }

            vpnInterface = established
            _isTunnelActive.value = true
            tunnelJob = serviceScope.launch { runTunnel(established) }
            Log.i(TAG, "Local DNS VPN packet processing started.")
        } catch (error: Exception) {
            Log.e(TAG, "Failed to establish local DNS VPN tunnel", error)
            stopVpnTunnel()
        }
    }

    private suspend fun runTunnel(tunnel: ParcelFileDescriptor) {
        val input = FileInputStream(tunnel.fileDescriptor)
        val output = FileOutputStream(tunnel.fileDescriptor)
        val buffer = ByteArray(MAX_PACKET_SIZE)

        try {
            ruleRepository.ensureDefaultRulesSeeded()
            while (currentCoroutineContext().isActive && vpnInterface === tunnel) {
                val packetLength = input.read(buffer)
                if (packetLength <= 0) continue
                val request = DnsPacketCodec.decode(buffer, packetLength) ?: continue

                try {
                    val appSettings = preferencesDataSource.settingsFlow.first()
                    val decision = if (appSettings.isShieldActive && appSettings.isDnsFilterEnabled) {
                        ruleRepository.evaluateDomain(
                            host = request.host,
                            enabledCategories = appSettings.enabledCategories,
                            rulesSnapshot = ruleRepository.rules.first()
                        )
                    } else {
                        null
                    }

                    val dnsResponse = if (decision?.isBlocked == true) {
                        DnsPacketCodec.buildNxDomain(request)
                    } else {
                        forwardToUpstream(request.dnsMessage) ?: DnsPacketCodec.buildServFail(request)
                    }

                    DnsPacketCodec.wrapResponse(request, dnsResponse)?.let(output::write)

                    if (decision?.isBlocked == true) {
                        runCatching {
                            auditRepository.logEvent(
                                AuditEvent(
                                    sourceApp = "LocalDnsVpn",
                                    targetDomainOrLabel = request.host,
                                    reason = AuditReason.DNS_BLOCK,
                                    actionTaken = "NXDOMAIN",
                                    details = decision.reason
                                )
                            )
                        }.onFailure { error ->
                            Log.w(TAG, "Unable to append local DNS audit event", error)
                        }
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    Log.w(TAG, "DNS request failed for ${request.host}", error)
                    DnsPacketCodec.wrapResponse(
                        request,
                        DnsPacketCodec.buildServFail(request)
                    )?.let(output::write)
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            if (currentCoroutineContext().isActive) {
                Log.e(TAG, "DNS TUN loop stopped unexpectedly", error)
            }
        } finally {
            if (vpnInterface === tunnel) {
                vpnInterface = null
                _isTunnelActive.value = false
                runCatching { tunnel.close() }
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
    }

    private fun forwardToUpstream(dnsMessage: ByteArray): ByteArray? {
        for (server in UPSTREAM_DNS_SERVERS) {
            val response = runCatching {
                DatagramSocket().use { socket ->
                    socket.soTimeout = UPSTREAM_TIMEOUT_MS
                    if (!protect(socket)) {
                        throw IllegalStateException("Could not protect upstream DNS socket from VPN routing.")
                    }
                    val upstream = InetAddress.getByName(server)
                    socket.send(DatagramPacket(dnsMessage, dnsMessage.size, upstream, DNS_PORT))
                    val responseBuffer = ByteArray(MAX_DNS_PACKET_SIZE)
                    val responsePacket = DatagramPacket(responseBuffer, responseBuffer.size)
                    socket.receive(responsePacket)
                    responseBuffer.copyOf(responsePacket.length)
                }
            }.getOrElse { error ->
                if (error !is SocketTimeoutException) {
                    Log.w(TAG, "Upstream DNS $server failed: ${error.localizedMessage}")
                }
                null
            }

            if (response != null && response.size >= DNS_HEADER_SIZE &&
                response[0] == dnsMessage[0] && response[1] == dnsMessage[1]
            ) return response
        }
        return null
    }

    private fun buildNotification(): Notification {
        val manager = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(
                    NOTIFICATION_CHANNEL_ID,
                    "AegisLens DNS Guard",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Indicates when local DNS filtering is active."
                }
            )
        }

        val openApp = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, NOTIFICATION_CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }

        return builder
            .setSmallIcon(android.R.drawable.stat_sys_warning)
            .setContentTitle("AegisLens DNS Guard")
            .setContentText("Local DNS rule filtering is active.")
            .setContentIntent(openApp)
            .setOngoing(true)
            .build()
    }

    private fun stopVpnTunnel() {
        tunnelJob?.cancel()
        tunnelJob = null
        try {
            vpnInterface?.close()
        } catch (error: Exception) {
            Log.w(TAG, "Error closing VPN interface", error)
        } finally {
            vpnInterface = null
            _isTunnelActive.value = false
            stopForeground(STOP_FOREGROUND_REMOVE)
        }
    }

    override fun onRevoke() {
        stopVpnTunnel()
        super.onRevoke()
    }

    override fun onDestroy() {
        stopVpnTunnel()
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "AegisDnsVpnService"
        const val ACTION_START = "com.example.vpn.ACTION_START"
        const val ACTION_STOP = "com.example.vpn.ACTION_STOP"
        private const val VPN_GATEWAY = "10.215.0.1"
        private const val VPN_DNS_SERVER = "10.215.0.2"
        private const val DNS_PORT = 53
        private const val DNS_HEADER_SIZE = 12
        private const val MAX_DNS_PACKET_SIZE = 4096
        private const val MAX_PACKET_SIZE = 32 * 1024
        private const val UPSTREAM_TIMEOUT_MS = 2500
        private const val NOTIFICATION_CHANNEL_ID = "aegislens_dns_guard"
        private const val NOTIFICATION_ID = 4102
        private val UPSTREAM_DNS_SERVERS = listOf("1.1.1.1", "8.8.8.8")

        private val _isTunnelActive = MutableStateFlow(false)
        val isTunnelActive = _isTunnelActive.asStateFlow()
    }
}

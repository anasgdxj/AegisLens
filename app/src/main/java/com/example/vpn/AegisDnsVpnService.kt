package com.example.vpn

import android.content.Intent
import android.net.VpnService
import android.os.ParcelFileDescriptor
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Local loopback DNS sinkhole VpnService.
 * Uses zero-root Android VpnService API to route local DNS queries toward a virtual interface.
 * Clearly communicates OS boundaries: Android allows only one active VPN at a time, and apps
 * enforcing DoH/DoT or hardcoded IP endpoints bypass standard system DNS routing.
 */
class AegisDnsVpnService : VpnService() {

    private var vpnInterface: ParcelFileDescriptor? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopVpnTunnel()
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_START -> {
                startVpnTunnel()
            }
        }
        return START_STICKY
    }

    private fun startVpnTunnel() {
        try {
            if (vpnInterface != null) return
            val builder = Builder()
                .setSession("AegisLens Local DNS Guard")
                .addAddress("10.215.0.1", 32)
                .addDnsServer("10.215.0.2")
                .addRoute("10.215.0.2", 32)
                .setMtu(1500)
                .setBlocking(false)

            vpnInterface = builder.establish()
            _isTunnelActive.value = vpnInterface != null
            Log.i(TAG, "Local DNS VPN tunnel established=${_isTunnelActive.value}")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to establish local DNS VPN tunnel", e)
            _isTunnelActive.value = false
        }
    }

    private fun stopVpnTunnel() {
        try {
            vpnInterface?.close()
        } catch (e: Exception) {
            Log.w(TAG, "Error closing VPN interface", e)
        } finally {
            vpnInterface = null
            _isTunnelActive.value = false
        }
    }

    override fun onRevoke() {
        stopVpnTunnel()
        super.onRevoke()
    }

    override fun onDestroy() {
        stopVpnTunnel()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "AegisDnsVpnService"
        const val ACTION_START = "com.example.vpn.ACTION_START"
        const val ACTION_STOP = "com.example.vpn.ACTION_STOP"

        private val _isTunnelActive = MutableStateFlow(false)
        val isTunnelActive: StateFlow<Boolean> = _isTunnelActive.asStateFlow()
    }
}

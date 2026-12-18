package com.example.diagnostics

import android.app.NotificationManager
import android.content.Context
import android.net.VpnService
import android.os.Build
import android.provider.Settings
import com.example.domain.model.CapabilityDiagnostic
import com.example.domain.model.CapabilityState
import com.example.vpn.AegisDnsVpnService

class CapabilityDiagnosticsInspector(private val context: Context) {

    fun inspectAll(): List<CapabilityDiagnostic> {
        val vpnNeedsConsent = runCatching { VpnService.prepare(context) != null }.getOrDefault(true)
        val vpnRunning = AegisDnsVpnService.isTunnelActive.value
        val vpnState = when {
            vpnRunning -> CapabilityState.ACTIVE
            !vpnNeedsConsent -> CapabilityState.READY
            else -> CapabilityState.READY_NEEDS_CONSENT
        }

        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        val notificationsEnabled = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            notificationManager?.areNotificationsEnabled() ?: true
        } else {
            true
        }

        return listOf(
            CapabilityDiagnostic(
                id = "vpn",
                titleEn = "Local DNS VPN Slot (VpnService)",
                titleAr = "منفذ VPN المحلي لـ DNS",
                state = vpnState,
                summaryEn = when {
                    vpnRunning -> "Local DNS tunnel active. Domain rules are enforced for standard DNS lookups."
                    !vpnNeedsConsent -> "VPN consent granted. Start tunnel from DNS Rules when ready."
                    else -> "User VPN consent not yet granted. Start the tunnel from DNS Rules to trigger Android's consent screen."
                },
                summaryAr = when {
                    vpnRunning -> "نفق DNS المحلي نشط ويطبّق قواعد الحجب على الاستعلامات القياسية."
                    !vpnNeedsConsent -> "تمت الموافقة على إذن VPN. يمكنك تشغيل النفق من تبويب القواعد."
                    else -> "لم تُمنح موافقة VPN بعد. شغّل النفق من تبويب قواعد DNS لإظهار نافذة موافقة أندرويد."
                },
                osLimitationNoteEn = "Coverage: IPv4 UDP DNS on port 53 only. DNS-over-TCP, IPv6 DNS, encrypted DoH/DoT and direct-IP traffic are not inspected. Android permits one active VPN slot.",
                osLimitationNoteAr = "نطاق التصفية: DNS عبر IPv4/UDP والمنفذ 53 فقط. لا تُفحص استعلامات TCP أو IPv6 أو DNS المشفر DoH/DoT أو الاتصالات المباشرة بعناوين IP. يسمح أندرويد بنفق VPN نشط واحد.",
                settingsAction = Settings.ACTION_VPN_SETTINGS
            ),
            CapabilityDiagnostic(
                id = "accessibility",
                titleEn = "Accessibility Inspection",
                titleAr = "فحص إمكانية الوصول (Accessibility)",
                state = CapabilityState.INTENTIONALLY_DISABLED,
                summaryEn = "Not requested and not used. AegisLens uses its in-app Safe Browser and Photo Picker instead of reading other apps' UI trees.",
                summaryAr = "غير مطلوب ولا يُستخدم. يعتمد AegisLens على المتصفح الآمن ومنتقي الصور داخل التطبيق بدلاً من قراءة واجهات التطبيقات الأخرى.",
                osLimitationNoteEn = "Privacy boundary: No Accessibility Service is declared or activated by AegisLens.",
                osLimitationNoteAr = "حد الخصوصية: لا يعلن AegisLens عن خدمة Accessibility ولا يفعّلها.",
                settingsAction = null
            ),
            CapabilityDiagnostic(
                id = "overlay",
                titleEn = "System Overlay Window",
                titleAr = "طبقة العرض العلوية (Overlay)",
                state = CapabilityState.INTENTIONALLY_DISABLED,
                summaryEn = "Not requested and not used. AegisLens renders blur and hide shields inside its own Compose screens.",
                summaryAr = "غير مطلوب ولا يُستخدم. يطبّق AegisLens التعتيم والحجب داخل شاشاته فقط.",
                osLimitationNoteEn = "Privacy boundary: SYSTEM_ALERT_WINDOW is not declared; external apps and DRM surfaces are not overlaid or inspected.",
                osLimitationNoteAr = "حد الخصوصية: لا يطلب التطبيق SYSTEM_ALERT_WINDOW ولا يعرض طبقات فوق التطبيقات الخارجية أو محتوى DRM.",
                settingsAction = null
            ),
            CapabilityDiagnostic(
                id = "drm_boundary",
                titleEn = "Encrypted & DRM Third-Party Apps",
                titleAr = "التطبيقات المشفرة ومحتوى DRM",
                state = CapabilityState.RESTRICTED_BY_OS,
                summaryEn = "Hard Android OS isolation boundary. AegisLens will never claim guaranteed pixel-level blocking inside external DRM/encrypted apps.",
                summaryAr = "عزل أمني صارم من نظام أندرويد؛ لا يدّعي AegisLens حجب الشاشة بالكامل داخل التطبيقات الخارجية المشفرة.",
                osLimitationNoteEn = "Graceful Degradation: Use DNS category rules to block distracting domains + Safe Browser & Focus Commitment Lock inside AegisLens.",
                osLimitationNoteAr = "التدرج الآمن: اعتمد على حجب النطاقات عبر DNS والمتصفح الآمن وقفل الالتزام داخل AegisLens.",
                settingsAction = null
            ),
            CapabilityDiagnostic(
                id = "notifications",
                titleEn = "Focus & Lock Alerts",
                titleAr = "تنبيهات التركيز والقفل",
                state = if (notificationsEnabled) CapabilityState.ACTIVE else CapabilityState.READY_NEEDS_CONSENT,
                summaryEn = if (notificationsEnabled) {
                    "Notifications are enabled for session milestones."
                } else {
                    "Notifications are disabled by Android or the user. Grant the runtime permission or enable app notifications in system settings."
                },
                summaryAr = if (notificationsEnabled) {
                    "التنبيهات مفعّلة لإشعارات جلسات التركيز."
                } else {
                    "التنبيهات معطلة من أندرويد أو من إعدادات المستخدم. امنح الإذن أو فعّل إشعارات التطبيق من إعدادات النظام."
                },
                settingsAction = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    Settings.ACTION_APP_NOTIFICATION_SETTINGS
                } else {
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS
                },
                osLimitationNoteEn = "Local-only alerts; no external push messaging or background telemetry.",
                osLimitationNoteAr = "تنبيهات محلية فقط دون تتبع سحابي أو رسائل خارجية."
            )
        )
    }
}

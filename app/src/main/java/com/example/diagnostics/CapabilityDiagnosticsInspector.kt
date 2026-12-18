package com.example.diagnostics

import android.app.NotificationManager
import android.content.Context
import android.content.ComponentName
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

        val accessibilityComponent = ComponentName(context, com.example.accessibility.AegisAppGuardService::class.java)
        val accessibilityEnabled = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ).orEmpty().split(':').any { ComponentName.unflattenFromString(it) == accessibilityComponent }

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
                state = if (accessibilityEnabled) CapabilityState.ACTIVE else CapabilityState.READY_NEEDS_CONSENT,
                summaryEn = if (accessibilityEnabled) "External app guard is enabled. It observes foreground package names only and does not retrieve window text or content." else "Optional external app guard is available. Select apps in this screen, then enable AegisLens App Guard in Android Accessibility settings.",
                summaryAr = if (accessibilityEnabled) "حماية التطبيقات الخارجية نشطة. تراقب أسماء الحزم الظاهرة فقط ولا تقرأ نصوص النوافذ أو محتواها." else "حماية التطبيقات الخارجية اختيارية ومتاحة. اختر التطبيقات ثم فعّل خدمة AegisLens من إعدادات إمكانية الوصول.",
                osLimitationNoteEn = "The service uses an Accessibility overlay only for apps selected by the user. Android/DRM protected surfaces may prevent coverage.",
                osLimitationNoteAr = "تستخدم الخدمة طبقة Accessibility للتطبيقات التي يحددها المستخدم فقط. قد تمنع قيود Android وDRM ظهور الحجب.",
                settingsAction = Settings.ACTION_ACCESSIBILITY_SETTINGS
            ),
            CapabilityDiagnostic(
                id = "overlay",
                titleEn = "System Overlay Window",
                titleAr = "طبقة العرض العلوية (Overlay)",
                state = if (accessibilityEnabled) CapabilityState.ACTIVE else CapabilityState.READY_NEEDS_CONSENT,
                summaryEn = if (accessibilityEnabled) "Accessibility overlay capability is active for user-selected blocked apps; no SYSTEM_ALERT_WINDOW permission is used." else "Overlay is provided through the optional Accessibility service and is not active until the user enables that service.",
                summaryAr = if (accessibilityEnabled) "طبقة الحجب عبر Accessibility نشطة للتطبيقات المحظورة التي اختارها المستخدم، دون إذن SYSTEM_ALERT_WINDOW." else "تُعرض طبقة الحجب عبر خدمة Accessibility الاختيارية، ولن تعمل قبل تفعيلها من المستخدم.",
                osLimitationNoteEn = "This is not a general overlay over every app. It appears only for selected packages; protected DRM windows can reject overlays.",
                osLimitationNoteAr = "ليست طبقة عامة فوق كل التطبيقات؛ تظهر فقط للتطبيقات المحددة، وقد تمنع نوافذ DRM المحمية عرضها.",
                settingsAction = Settings.ACTION_ACCESSIBILITY_SETTINGS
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

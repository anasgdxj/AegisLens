package com.example.diagnostics

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.NotificationManager
import android.content.Context
import android.net.VpnService
import android.os.Build
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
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

        val canDrawOverlays = runCatching { Settings.canDrawOverlays(context) }.getOrDefault(false)

        val accessibilityManager = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
        val enabledServices = runCatching {
            accessibilityManager?.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
                ?: emptyList()
        }.getOrDefault(emptyList())
        val selfAccessibilityActive = enabledServices.any {
            it.resolveInfo?.serviceInfo?.packageName == context.packageName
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
                    else -> "User VPN consent not yet granted. Tap below or enable in DNS Rules."
                },
                summaryAr = when {
                    vpnRunning -> "نفق DNS المحلي نشط ويطبّق قواعد الحجب على الاستعلامات القياسية."
                    !vpnNeedsConsent -> "تمت الموافقة على إذن VPN. يمكنك تشغيل النفق من تبويب القواعد."
                    else -> "لم تُمنح موافقة VPN بعد. اضغط أدناه أو فعّلها من قواعد DNS."
                },
                osLimitationNoteEn = "Coverage: IPv4 UDP DNS on port 53 only. DNS-over-TCP, IPv6 DNS, encrypted DoH/DoT and direct-IP traffic are not inspected. Android permits one active VPN slot.",
                osLimitationNoteAr = "نطاق التصفية: DNS عبر IPv4/UDP والمنفذ 53 فقط. لا تُفحص استعلامات TCP أو IPv6 أو DNS المشفر DoH/DoT أو الاتصالات المباشرة بعناوين IP. يسمح أندرويد بنفق VPN نشط واحد.",
                settingsAction = Settings.ACTION_VPN_SETTINGS
            ),
            CapabilityDiagnostic(
                id = "accessibility",
                titleEn = "Accessibility Inspection",
                titleAr = "فحص إمكانية الوصول (Accessibility)",
                state = if (selfAccessibilityActive) CapabilityState.ACTIVE else CapabilityState.INTENTIONALLY_DISABLED,
                summaryEn = "Intentionally omitted (${enabledServices.size} third-party services active on device). AegisLens uses an in-app Safe Browser & Photo Picker instead of reading other apps' UI trees.",
                summaryAr = "معطّل عمداً لحماية الخصوصية والامتثال لسياسات Google Play. يعتمد AegisLens على المتصفح الآمن ومنتقي الصور بدلاً من قراءة واجهات التطبيقات الأخرى.",
                osLimitationNoteEn = "OS Boundary: Even with Accessibility, Android sandboxes and FLAG_SECURE prevent reading or blocking pixels inside encrypted/DRM video players.",
                osLimitationNoteAr = "حدود النظام: حتى مع خدمات الوصول، تمنع قيود أندرويد وFLAG_SECURE قراءة أو حجب الشاشة داخل التطبيقات المشفرة أو المحمية بـ DRM.",
                settingsAction = Settings.ACTION_ACCESSIBILITY_SETTINGS
            ),
            CapabilityDiagnostic(
                id = "overlay",
                titleEn = "System Overlay Window",
                titleAr = "طبقة العرض العلوية (Overlay)",
                state = if (canDrawOverlays) CapabilityState.ACTIVE else CapabilityState.INTENTIONALLY_DISABLED,
                summaryEn = if (canDrawOverlays) {
                    "System overlay permission is enabled in OS settings."
                } else {
                    "Not requested (privacy-first). AegisLens renders blur/hide shields directly inside Compose surfaces."
                },
                summaryAr = if (canDrawOverlays) {
                    "إذن الطبقة العلوية مفعّل من إعدادات النظام."
                } else {
                    "غير مطلوب حفاظاً على الخصوصية؛ يطبّق AegisLens التعتيم والحجب داخل واجهة التطبيق مباشرة."
                },
                osLimitationNoteEn = "OS Boundary: System overlays cannot inspect or reliably mask DRM-protected hardware surfaces and are restricted on modern Android versions.",
                osLimitationNoteAr = "حدود النظام: لا تستطيع طبقات العرض فحص أو تغطية مشغلات DRM المحمية عتادياً وتخضع لقيود مشددة في أندرويد الحديث.",
                settingsAction = Settings.ACTION_MANAGE_OVERLAY_PERMISSION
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
                settingsAction = Settings.ACTION_APPLICATION_DETAILS_SETTINGS
            ),
            CapabilityDiagnostic(
                id = "notifications",
                titleEn = "Focus & Lock Alerts",
                titleAr = "تنبيهات التركيز والقفل",
                state = if (notificationsEnabled) CapabilityState.ACTIVE else CapabilityState.READY_NEEDS_CONSENT,
                summaryEn = if (notificationsEnabled) {
                    "Notifications enabled for session milestones."
                } else {
                    "Notifications disabled in system settings; focus timers still operate in-app."
                },
                summaryAr = if (notificationsEnabled) {
                    "التنبيهات مفعّلة لإشعارات جلسات التركيز."
                } else {
                    "التنبيهات معطلة في إعدادات النظام؛ مؤقت التركيز يعمل داخل التطبيق."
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

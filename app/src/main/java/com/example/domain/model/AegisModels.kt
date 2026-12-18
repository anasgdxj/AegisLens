package com.example.domain.model

enum class ProtectionProfile {
    BALANCED,
    STRICT,
    DEEP_FOCUS,
    CUSTOM
}

enum class RuleListType {
    BLOCKLIST,
    ALLOWLIST
}

enum class RuleCategory {
    ADULT_EXPLICIT,
    TRACKERS,
    SHORT_FORM_FEEDS,
    SOCIAL_DISTRACTIONS,
    GAMBLING_IMPULSE,
    CUSTOM
}

enum class OverlayMode {
    BLUR,
    HIDE,
    REVEAL_WARNING
}

enum class AuditReason {
    DNS_BLOCK,
    MEDIA_BLUR,
    BROWSER_GUARD,
    FOCUS_LOCK,
    VIDEO_SCAN
}

enum class AppLanguage {
    ENGLISH,
    ARABIC
}

data class DnsRule(
    val id: Long = 0L,
    val domain: String,
    val listType: RuleListType,
    val category: RuleCategory,
    val isEnabled: Boolean = true,
    val hitCount: Int = 0,
    val createdAtMs: Long = System.currentTimeMillis()
)

data class AuditEvent(
    val id: Long = 0L,
    val timestampMs: Long = System.currentTimeMillis(),
    val sourceApp: String,
    val targetDomainOrLabel: String,
    val reason: AuditReason,
    val confidence: Float? = null,
    val actionTaken: String,
    val details: String
)

data class FocusSessionRecord(
    val id: Long = 0L,
    val durationMinutes: Int,
    val completedAtMs: Long = System.currentTimeMillis(),
    val profileUsed: ProtectionProfile
)

data class DailyDisciplinePoint(
    val dayIndexFromMonday: Int,
    val focusMinutes: Int,
    val blockedEvents: Int
)

data class AegisSettings(
    val isShieldActive: Boolean = true,
    val isDnsFilterEnabled: Boolean = true,
    val isMediaBlurEnabled: Boolean = true,
    val activeProfile: ProtectionProfile = ProtectionProfile.BALANCED,
    val sensitivityThreshold: Float = 0.65f,
    val overlayMode: OverlayMode = OverlayMode.BLUR,
    val commitmentLockUntilMs: Long = 0L,
    val cooldownMinutes: Int = 15,
    val focusTimerEndAtMs: Long = 0L,
    val focusTimerDurationMinutes: Int = 25,
    val focusTimerRemainingSeconds: Int = 25 * 60,
    val enabledCategories: Set<RuleCategory> = setOf(
        RuleCategory.ADULT_EXPLICIT,
        RuleCategory.TRACKERS,
        RuleCategory.GAMBLING_IMPULSE
    ),
    val darkThemeOverride: Boolean? = null,
    val language: AppLanguage = AppLanguage.ENGLISH
) {
    fun isCommitmentLocked(nowMs: Long = System.currentTimeMillis()): Boolean =
        commitmentLockUntilMs > nowMs

    fun remainingLockSeconds(nowMs: Long = System.currentTimeMillis()): Long =
        ((commitmentLockUntilMs - nowMs).coerceAtLeast(0L)) / 1000L
}

enum class CapabilityState {
    ACTIVE,
    READY,
    READY_NEEDS_CONSENT,
    INTENTIONALLY_DISABLED,
    RESTRICTED_BY_OS
}

data class CapabilityDiagnostic(
    val id: String,
    val titleEn: String,
    val titleAr: String,
    val state: CapabilityState,
    val summaryEn: String,
    val summaryAr: String,
    val osLimitationNoteEn: String,
    val osLimitationNoteAr: String,
    val settingsAction: String? = null
)

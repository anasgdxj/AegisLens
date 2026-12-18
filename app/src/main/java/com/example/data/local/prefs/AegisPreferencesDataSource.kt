package com.example.data.local.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.domain.model.AegisSettings
import com.example.domain.model.AppLanguage
import com.example.domain.model.OverlayMode
import com.example.domain.model.ProtectionProfile
import com.example.domain.model.RuleCategory
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.aegisDataStore: DataStore<Preferences> by preferencesDataStore(name = "aegislens_prefs")

class AegisPreferencesDataSource(private val context: Context) {
    private object Keys {
        val SHIELD_ACTIVE = booleanPreferencesKey("shield_active")
        val DNS_ENABLED = booleanPreferencesKey("dns_enabled")
        val MEDIA_BLUR_ENABLED = booleanPreferencesKey("media_blur_enabled")
        val ACTIVE_PROFILE = stringPreferencesKey("active_profile")
        val SENSITIVITY_THRESHOLD = floatPreferencesKey("sensitivity_threshold")
        val OVERLAY_MODE = stringPreferencesKey("overlay_mode")
        val COMMITMENT_LOCK_UNTIL = longPreferencesKey("commitment_lock_until")
        val COOLDOWN_MINUTES = intPreferencesKey("cooldown_minutes")
        val FOCUS_TIMER_END_AT = longPreferencesKey("focus_timer_end_at")
        val FOCUS_TIMER_DURATION = intPreferencesKey("focus_timer_duration")
        val FOCUS_TIMER_REMAINING = intPreferencesKey("focus_timer_remaining")
        val ENABLED_CATEGORIES = stringSetPreferencesKey("enabled_categories")
        val DARK_THEME_OVERRIDE = stringPreferencesKey("dark_theme_override")
        val APP_LANGUAGE = stringPreferencesKey("app_language")
    }

    val settingsFlow: Flow<AegisSettings> = context.aegisDataStore.data.map { prefs ->
        val defaultCategories = setOf(
            RuleCategory.ADULT_EXPLICIT.name,
            RuleCategory.TRACKERS.name,
            RuleCategory.GAMBLING_IMPULSE.name
        )
        val categories = (prefs[Keys.ENABLED_CATEGORIES] ?: defaultCategories)
            .mapNotNull { name -> runCatching { RuleCategory.valueOf(name) }.getOrNull() }
            .toSet()

        val darkOverride = when (prefs[Keys.DARK_THEME_OVERRIDE]) {
            "DARK" -> true
            "LIGHT" -> false
            else -> null
        }

        AegisSettings(
            isShieldActive = prefs[Keys.SHIELD_ACTIVE] ?: true,
            isDnsFilterEnabled = prefs[Keys.DNS_ENABLED] ?: true,
            isMediaBlurEnabled = prefs[Keys.MEDIA_BLUR_ENABLED] ?: true,
            activeProfile = prefs[Keys.ACTIVE_PROFILE]?.let {
                runCatching { ProtectionProfile.valueOf(it) }.getOrNull()
            } ?: ProtectionProfile.BALANCED,
            sensitivityThreshold = prefs[Keys.SENSITIVITY_THRESHOLD] ?: 0.65f,
            overlayMode = prefs[Keys.OVERLAY_MODE]?.let {
                runCatching { OverlayMode.valueOf(it) }.getOrNull()
            } ?: OverlayMode.BLUR,
            commitmentLockUntilMs = prefs[Keys.COMMITMENT_LOCK_UNTIL] ?: 0L,
            cooldownMinutes = prefs[Keys.COOLDOWN_MINUTES] ?: 15,
            focusTimerEndAtMs = prefs[Keys.FOCUS_TIMER_END_AT] ?: 0L,
            focusTimerDurationMinutes = (prefs[Keys.FOCUS_TIMER_DURATION] ?: 25).coerceIn(1, 240),
            focusTimerRemainingSeconds = (prefs[Keys.FOCUS_TIMER_REMAINING] ?: 25 * 60).coerceAtLeast(0),
            enabledCategories = categories,
            darkThemeOverride = darkOverride,
            language = prefs[Keys.APP_LANGUAGE]?.let {
                runCatching { AppLanguage.valueOf(it) }.getOrNull()
            } ?: AppLanguage.ENGLISH
        )
    }

    suspend fun update(transform: (AegisSettings) -> AegisSettings) {
        context.aegisDataStore.edit { prefs ->
            val current = AegisSettings(
                isShieldActive = prefs[Keys.SHIELD_ACTIVE] ?: true,
                isDnsFilterEnabled = prefs[Keys.DNS_ENABLED] ?: true,
                isMediaBlurEnabled = prefs[Keys.MEDIA_BLUR_ENABLED] ?: true,
                activeProfile = prefs[Keys.ACTIVE_PROFILE]?.let {
                    runCatching { ProtectionProfile.valueOf(it) }.getOrNull()
                } ?: ProtectionProfile.BALANCED,
                sensitivityThreshold = prefs[Keys.SENSITIVITY_THRESHOLD] ?: 0.65f,
                overlayMode = prefs[Keys.OVERLAY_MODE]?.let {
                    runCatching { OverlayMode.valueOf(it) }.getOrNull()
                } ?: OverlayMode.BLUR,
                commitmentLockUntilMs = prefs[Keys.COMMITMENT_LOCK_UNTIL] ?: 0L,
                cooldownMinutes = prefs[Keys.COOLDOWN_MINUTES] ?: 15,
                focusTimerEndAtMs = prefs[Keys.FOCUS_TIMER_END_AT] ?: 0L,
                focusTimerDurationMinutes = (prefs[Keys.FOCUS_TIMER_DURATION] ?: 25).coerceIn(1, 240),
                focusTimerRemainingSeconds = (prefs[Keys.FOCUS_TIMER_REMAINING] ?: 25 * 60).coerceAtLeast(0),
                enabledCategories = (prefs[Keys.ENABLED_CATEGORIES] ?: setOf(
                    RuleCategory.ADULT_EXPLICIT.name,
                    RuleCategory.TRACKERS.name,
                    RuleCategory.GAMBLING_IMPULSE.name
                )).mapNotNull { runCatching { RuleCategory.valueOf(it) }.getOrNull() }.toSet(),
                darkThemeOverride = when (prefs[Keys.DARK_THEME_OVERRIDE]) {
                    "DARK" -> true
                    "LIGHT" -> false
                    else -> null
                },
                language = prefs[Keys.APP_LANGUAGE]?.let {
                    runCatching { AppLanguage.valueOf(it) }.getOrNull()
                } ?: AppLanguage.ENGLISH
            )
            val updated = transform(current)
            prefs[Keys.SHIELD_ACTIVE] = updated.isShieldActive
            prefs[Keys.DNS_ENABLED] = updated.isDnsFilterEnabled
            prefs[Keys.MEDIA_BLUR_ENABLED] = updated.isMediaBlurEnabled
            prefs[Keys.ACTIVE_PROFILE] = updated.activeProfile.name
            prefs[Keys.SENSITIVITY_THRESHOLD] = updated.sensitivityThreshold
            prefs[Keys.OVERLAY_MODE] = updated.overlayMode.name
            prefs[Keys.COMMITMENT_LOCK_UNTIL] = updated.commitmentLockUntilMs
            prefs[Keys.COOLDOWN_MINUTES] = updated.cooldownMinutes
            prefs[Keys.FOCUS_TIMER_END_AT] = updated.focusTimerEndAtMs
            prefs[Keys.FOCUS_TIMER_DURATION] = updated.focusTimerDurationMinutes.coerceIn(1, 240)
            prefs[Keys.FOCUS_TIMER_REMAINING] = updated.focusTimerRemainingSeconds.coerceAtLeast(0)
            prefs[Keys.ENABLED_CATEGORIES] = updated.enabledCategories.map { it.name }.toSet()
            prefs[Keys.DARK_THEME_OVERRIDE] = when (updated.darkThemeOverride) {
                true -> "DARK"
                false -> "LIGHT"
                null -> "SYSTEM"
            }
            prefs[Keys.APP_LANGUAGE] = updated.language.name
        }
    }
}

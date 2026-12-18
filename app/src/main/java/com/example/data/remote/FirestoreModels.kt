package com.example.data.remote

import androidx.annotation.Keep
import com.example.domain.model.OverlayMode
import com.example.domain.model.ProtectionProfile
import com.example.domain.model.RuleCategory
import com.example.domain.model.RuleListType
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class CloudDnsRule(
    @DocumentId val id: String = "",
    val userId: String = "",
    val domain: String = "",
    val listType: String = RuleListType.BLOCKLIST.name,
    val category: String = RuleCategory.CUSTOM.name,
    val ruleEnabled: Boolean = true,
    val hitCount: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun listTypeEnum(): RuleListType =
        RuleListType.entries.firstOrNull { it.name == listType } ?: RuleListType.BLOCKLIST

    fun categoryEnum(): RuleCategory =
        RuleCategory.entries.firstOrNull { it.name == category } ?: RuleCategory.CUSTOM
}

@Keep
@IgnoreExtraProperties
data class CloudFocusSession(
    @DocumentId val id: String = "",
    val userId: String = "",
    val durationMinutes: Long = 25L,
    val profileUsed: String = ProtectionProfile.BALANCED.name,
    @ServerTimestamp val createdAt: Timestamp? = null
) {
    fun profileEnum(): ProtectionProfile =
        ProtectionProfile.entries.firstOrNull { it.name == profileUsed } ?: ProtectionProfile.BALANCED
}

@Keep
@IgnoreExtraProperties
data class CloudShieldProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val activeProfile: String = ProtectionProfile.BALANCED.name,
    val sensitivityThreshold: Double = 0.65,
    val overlayMode: String = OverlayMode.BLUR.name,
    val cooldownMinutes: Long = 15L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun profileEnum(): ProtectionProfile =
        ProtectionProfile.entries.firstOrNull { it.name == activeProfile } ?: ProtectionProfile.BALANCED

    fun overlayModeEnum(): OverlayMode =
        OverlayMode.entries.firstOrNull { it.name == overlayMode } ?: OverlayMode.BLUR
}

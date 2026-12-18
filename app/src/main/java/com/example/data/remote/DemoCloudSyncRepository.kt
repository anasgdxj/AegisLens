package com.example.data.remote

import com.example.domain.model.OverlayMode
import com.example.domain.model.ProtectionProfile
import com.example.domain.model.RuleCategory
import com.example.domain.model.RuleListType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/**
 * Offline adapter used when google-services.json is absent.
 * It never pretends that data has been uploaded: Room and DataStore remain the source of truth.
 */
class DemoCloudSyncRepository : CloudSyncRepository {

    override fun observeCloudRules(userId: String): Flow<List<CloudDnsRule>> =
        flowOf(emptyList())

    override fun observeCloudFocusSessions(userId: String): Flow<List<CloudFocusSession>> =
        flowOf(emptyList())

    override fun observeCloudShieldProfile(userId: String): Flow<CloudShieldProfile?> =
        flowOf(null)

    override suspend fun addCloudRule(
        domain: String,
        listType: RuleListType,
        category: RuleCategory
    ): Result<Unit> = localOnlyResult()

    override suspend fun updateCloudRule(
        ruleId: String,
        ruleEnabled: Boolean
    ): Result<Unit> = localOnlyResult()

    override suspend fun deleteCloudRule(ruleId: String): Result<Unit> =
        localOnlyResult()

    override suspend fun logCloudFocusSession(
        durationMinutes: Int,
        profileUsed: ProtectionProfile
    ): Result<Unit> = localOnlyResult()

    override suspend fun saveCloudShieldProfile(
        activeProfile: ProtectionProfile,
        sensitivityThreshold: Float,
        overlayMode: OverlayMode,
        cooldownMinutes: Int
    ): Result<Unit> = localOnlyResult()

    private fun localOnlyResult(): Result<Unit> = Result.failure(
        IllegalStateException(
            "Local demo mode: this change is saved on this device; cloud sync is not configured."
        )
    )
}

package com.example.data.repository

import com.example.data.local.db.AuditEventDao
import com.example.data.local.db.AuditEventEntity
import com.example.data.local.db.DnsRuleDao
import com.example.data.local.db.DnsRuleEntity
import com.example.data.local.db.FocusSessionDao
import com.example.data.local.db.FocusSessionEntity
import com.example.data.local.prefs.AegisPreferencesDataSource
import com.example.domain.model.AegisSettings
import com.example.domain.model.AuditEvent
import com.example.domain.model.DnsRule
import com.example.domain.model.FocusSessionRecord
import com.example.domain.model.ProtectionProfile
import com.example.domain.model.RuleCategory
import com.example.domain.model.RuleListType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

interface RuleRepository {
    val rules: Flow<List<DnsRule>>
    suspend fun ensureDefaultRulesSeeded()
    suspend fun addRule(domain: String, listType: RuleListType, category: RuleCategory)
    suspend fun toggleRule(ruleId: Long, enabled: Boolean)
    suspend fun deleteRule(ruleId: Long)
    suspend fun evaluateDomain(
        host: String,
        enabledCategories: Set<RuleCategory>,
        rulesSnapshot: List<DnsRule>
    ): DomainDecision
}

data class DomainDecision(
    val isBlocked: Boolean,
    val matchedRule: DnsRule? = null,
    val reason: String
)

interface AuditRepository {
    val auditEvents: Flow<List<AuditEvent>>
    val focusSessions: Flow<List<FocusSessionRecord>>
    suspend fun logEvent(event: AuditEvent)
    suspend fun clearAuditLog()
    suspend fun logFocusSession(durationMinutes: Int, profileUsed: ProtectionProfile)
}

interface PreferencesRepository {
    val settings: Flow<AegisSettings>
    suspend fun updateSettings(transform: (AegisSettings) -> AegisSettings)
}

class RoomRuleRepository(
    private val dao: DnsRuleDao
) : RuleRepository {

    override val rules: Flow<List<DnsRule>> = dao.observeAllRules().map { list ->
        list.map { it.toDomain() }
    }

    override suspend fun ensureDefaultRulesSeeded() {
        if (dao.getRuleCount() == 0) {
            val now = System.currentTimeMillis()
            val defaults = listOf(
                DnsRuleEntity(0L, "doubleclick.net", RuleListType.BLOCKLIST.name, RuleCategory.TRACKERS.name, true, 0, now),
                DnsRuleEntity(0L, "ads.google.com", RuleListType.BLOCKLIST.name, RuleCategory.TRACKERS.name, true, 0, now - 1000),
                DnsRuleEntity(0L, "analytics.tiktok.com", RuleListType.BLOCKLIST.name, RuleCategory.SHORT_FORM_FEEDS.name, true, 0, now - 2000),
                DnsRuleEntity(0L, "shorts.youtube.com", RuleListType.BLOCKLIST.name, RuleCategory.SHORT_FORM_FEEDS.name, true, 0, now - 3000),
                DnsRuleEntity(0L, "reels.instagram.com", RuleListType.BLOCKLIST.name, RuleCategory.SOCIAL_DISTRACTIONS.name, true, 0, now - 4000),
                DnsRuleEntity(0L, "bet365.com", RuleListType.BLOCKLIST.name, RuleCategory.GAMBLING_IMPULSE.name, true, 0, now - 5000),
                DnsRuleEntity(0L, "wikipedia.org", RuleListType.ALLOWLIST.name, RuleCategory.CUSTOM.name, true, 0, now - 6000),
                DnsRuleEntity(0L, "developer.android.com", RuleListType.ALLOWLIST.name, RuleCategory.CUSTOM.name, true, 0, now - 7000)
            )
            dao.insertAll(defaults)
        }
    }

    override suspend fun addRule(domain: String, listType: RuleListType, category: RuleCategory) {
        val cleaned = normalizeHost(domain)
        if (cleaned.isBlank()) return
        dao.insertRule(
            DnsRuleEntity.fromDomain(
                DnsRule(
                    domain = cleaned,
                    listType = listType,
                    category = category,
                    isEnabled = true
                )
            )
        )
    }

    override suspend fun toggleRule(ruleId: Long, enabled: Boolean) {
        dao.setRuleEnabled(ruleId, enabled)
    }

    override suspend fun deleteRule(ruleId: Long) {
        dao.deleteRule(ruleId)
    }

    override suspend fun evaluateDomain(
        host: String,
        enabledCategories: Set<RuleCategory>,
        rulesSnapshot: List<DnsRule>
    ): DomainDecision {
        val normalized = normalizeHost(host)
        if (normalized.isBlank()) {
            return DomainDecision(isBlocked = false, reason = "Empty host")
        }

        // Allowlist takes precedence
        val allowMatch = rulesSnapshot.firstOrNull { rule ->
            rule.isEnabled &&
                rule.listType == RuleListType.ALLOWLIST &&
                matchesDomain(normalized, rule.domain)
        }
        if (allowMatch != null) {
            if (allowMatch.id > 0L) dao.incrementHitCount(allowMatch.id)
            return DomainDecision(isBlocked = false, matchedRule = allowMatch, reason = "Allowlisted (${allowMatch.domain})")
        }

        val blockMatch = rulesSnapshot.firstOrNull { rule ->
            rule.isEnabled &&
                rule.listType == RuleListType.BLOCKLIST &&
                (rule.category == RuleCategory.CUSTOM || rule.category in enabledCategories) &&
                matchesDomain(normalized, rule.domain)
        }
        if (blockMatch != null) {
            if (blockMatch.id > 0L) dao.incrementHitCount(blockMatch.id)
            return DomainDecision(
                isBlocked = true,
                matchedRule = blockMatch,
                reason = "Blocked by ${blockMatch.category.name} rule (${blockMatch.domain})"
            )
        }

        return DomainDecision(isBlocked = false, reason = "Allowed (no blocking rule matched)")
    }

    companion object {
        fun normalizeHost(input: String): String {
            return input.trim()
                .lowercase()
                .removePrefix("https://")
                .removePrefix("http://")
                .substringBefore("/")
                .substringBefore("?")
                .substringBefore(":")
                .removePrefix("www.")
        }

        fun matchesDomain(host: String, pattern: String): Boolean {
            val cleanPattern = normalizeHost(pattern)
            return host == cleanPattern || host.endsWith(".$cleanPattern")
        }
    }
}

class RoomAuditRepository(
    private val auditDao: AuditEventDao,
    private val focusDao: FocusSessionDao
) : AuditRepository {
    override val auditEvents: Flow<List<AuditEvent>> = auditDao.observeEvents().map { list ->
        list.map { it.toDomain() }
    }

    override val focusSessions: Flow<List<FocusSessionRecord>> = focusDao.observeSessions().map { list ->
        list.map { it.toDomain() }
    }

    override suspend fun logEvent(event: AuditEvent) {
        auditDao.insertEvent(AuditEventEntity.fromDomain(event))
    }

    override suspend fun clearAuditLog() {
        auditDao.clearAll()
    }

    override suspend fun logFocusSession(durationMinutes: Int, profileUsed: ProtectionProfile) {
        focusDao.insertSession(
            FocusSessionEntity.fromDomain(
                FocusSessionRecord(
                    durationMinutes = durationMinutes,
                    profileUsed = profileUsed
                )
            )
        )
    }
}

class DataStorePreferencesRepository(
    private val dataSource: AegisPreferencesDataSource
) : PreferencesRepository {
    override val settings: Flow<AegisSettings> = dataSource.settingsFlow

    override suspend fun updateSettings(transform: (AegisSettings) -> AegisSettings) {
        dataSource.update(transform)
    }
}

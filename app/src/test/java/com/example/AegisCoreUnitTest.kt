package com.example

import com.example.data.local.db.DnsRuleDao
import com.example.data.local.db.DnsRuleEntity
import com.example.data.repository.RoomRuleRepository
import com.example.domain.model.AegisSettings
import com.example.domain.model.AuditEvent
import com.example.domain.model.AuditReason
import com.example.domain.model.DnsRule
import com.example.domain.model.FocusSessionRecord
import com.example.domain.model.ProtectionProfile
import com.example.domain.model.RuleCategory
import com.example.domain.model.RuleListType
import com.example.ui.viewmodel.AegisViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private class FakeDnsRuleDao : DnsRuleDao {
    private val items = MutableStateFlow<List<DnsRuleEntity>>(emptyList())
    val incrementedIds = mutableListOf<Long>()

    override fun observeAllRules(): Flow<List<DnsRuleEntity>> = items
    override suspend fun getRuleCount(): Int = items.value.size
    override suspend fun insertRule(rule: DnsRuleEntity): Long = rule.id
    override suspend fun insertAll(rules: List<DnsRuleEntity>) { items.value = rules }
    override suspend fun setRuleEnabled(ruleId: Long, enabled: Boolean) {}
    override suspend fun incrementHitCount(ruleId: Long) { incrementedIds.add(ruleId) }
    override suspend fun deleteRule(ruleId: Long) {}
}

class AegisCoreUnitTest {

    @Test
    fun `allowlist overrides blocklist and matches subdomains`() = runTest {
        val fakeDao = FakeDnsRuleDao()
        val repo = RoomRuleRepository(fakeDao)
        val rules = listOf(
            DnsRule(
                id = 1L,
                domain = "youtube.com",
                listType = RuleListType.BLOCKLIST,
                category = RuleCategory.SHORT_FORM_FEEDS,
                isEnabled = true
            ),
            DnsRule(
                id = 2L,
                domain = "edu.youtube.com",
                listType = RuleListType.ALLOWLIST,
                category = RuleCategory.CUSTOM,
                isEnabled = true
            )
        )

        val blocked = repo.evaluateDomain(
            host = "https://www.m.youtube.com/shorts",
            enabledCategories = setOf(RuleCategory.SHORT_FORM_FEEDS),
            rulesSnapshot = rules
        )
        assertTrue(blocked.isBlocked)
        assertEquals(1L, blocked.matchedRule?.id)
        assertEquals(listOf(1L), fakeDao.incrementedIds)

        val allowed = repo.evaluateDomain(
            host = "https://edu.youtube.com/watch",
            enabledCategories = setOf(RuleCategory.SHORT_FORM_FEEDS),
            rulesSnapshot = rules
        )
        assertFalse(allowed.isBlocked)
        assertEquals(2L, allowed.matchedRule?.id)
    }

    @Test
    fun `disabled category does not block non-custom rules`() = runTest {
        val repo = RoomRuleRepository(FakeDnsRuleDao())
        val rules = listOf(
            DnsRule(
                id = 5L,
                domain = "reels.instagram.com",
                listType = RuleListType.BLOCKLIST,
                category = RuleCategory.SOCIAL_DISTRACTIONS,
                isEnabled = true
            )
        )

        val decision = repo.evaluateDomain(
            host = "https://reels.instagram.com",
            enabledCategories = setOf(RuleCategory.TRACKERS),
            rulesSnapshot = rules
        )
        assertFalse(decision.isBlocked)
    }

    @Test
    fun `commitment lock accurately computes remaining window`() {
        val now = 1_000_000L
        val locked = AegisSettings(commitmentLockUntilMs = now + 90_000L)
        assertTrue(locked.isCommitmentLocked(now))
        assertEquals(90L, locked.remainingLockSeconds(now))

        val expired = AegisSettings(commitmentLockUntilMs = now - 1_000L)
        assertFalse(expired.isCommitmentLocked(now))
        assertEquals(0L, expired.remainingLockSeconds(now))
    }

    @Test
    fun `weekly summary aggregates focus minutes and audit events`() {
        val now = System.currentTimeMillis()
        val events = listOf(
            AuditEvent(
                timestampMs = now,
                sourceApp = "SafeBrowser",
                targetDomainOrLabel = "shorts.youtube.com",
                reason = AuditReason.BROWSER_GUARD,
                actionTaken = "Blocked",
                details = "Rule match"
            )
        )
        val sessions = listOf(
            FocusSessionRecord(
                durationMinutes = 25,
                completedAtMs = now,
                profileUsed = ProtectionProfile.STRICT
            )
        )
        val summary = AegisViewModel.buildWeeklySummary(events, sessions, now)
        assertEquals(7, summary.size)
        assertEquals(25, summary.last().focusMinutes)
        assertEquals(1, summary.last().blockedEvents)
    }

    @Test
    fun `url normalization adds https prefix when missing`() {
        assertEquals("https://developer.android.com", AegisViewModel.normalizeUrlInput("developer.android.com"))
        assertEquals("http://localhost:8080", AegisViewModel.normalizeUrlInput("http://localhost:8080"))
    }
}

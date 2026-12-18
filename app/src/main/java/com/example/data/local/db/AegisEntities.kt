package com.example.data.local.db

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.domain.model.AuditEvent
import com.example.domain.model.AuditReason
import com.example.domain.model.DnsRule
import com.example.domain.model.FocusSessionRecord
import com.example.domain.model.ProtectionProfile
import com.example.domain.model.RuleCategory
import com.example.domain.model.RuleListType

@Entity(tableName = "dns_rules")
data class DnsRuleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val domain: String,
    val listType: String,
    val category: String,
    val isEnabled: Boolean,
    val hitCount: Int,
    val createdAtMs: Long
) {
    fun toDomain(): DnsRule = DnsRule(
        id = id,
        domain = domain,
        listType = runCatching { RuleListType.valueOf(listType) }.getOrDefault(RuleListType.BLOCKLIST),
        category = runCatching { RuleCategory.valueOf(category) }.getOrDefault(RuleCategory.CUSTOM),
        isEnabled = isEnabled,
        hitCount = hitCount,
        createdAtMs = createdAtMs
    )

    companion object {
        fun fromDomain(rule: DnsRule): DnsRuleEntity = DnsRuleEntity(
            id = rule.id,
            domain = rule.domain.trim().lowercase(),
            listType = rule.listType.name,
            category = rule.category.name,
            isEnabled = rule.isEnabled,
            hitCount = rule.hitCount,
            createdAtMs = rule.createdAtMs
        )
    }
}

@Entity(tableName = "audit_events")
data class AuditEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val timestampMs: Long,
    val sourceApp: String,
    val targetDomainOrLabel: String,
    val reason: String,
    val confidence: Float?,
    val actionTaken: String,
    val details: String
) {
    fun toDomain(): AuditEvent = AuditEvent(
        id = id,
        timestampMs = timestampMs,
        sourceApp = sourceApp,
        targetDomainOrLabel = targetDomainOrLabel,
        reason = runCatching { AuditReason.valueOf(reason) }.getOrDefault(AuditReason.BROWSER_GUARD),
        confidence = confidence,
        actionTaken = actionTaken,
        details = details
    )

    companion object {
        fun fromDomain(event: AuditEvent): AuditEventEntity = AuditEventEntity(
            id = event.id,
            timestampMs = event.timestampMs,
            sourceApp = event.sourceApp,
            targetDomainOrLabel = event.targetDomainOrLabel,
            reason = event.reason.name,
            confidence = event.confidence,
            actionTaken = event.actionTaken,
            details = event.details
        )
    }
}

@Entity(tableName = "focus_sessions")
data class FocusSessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val durationMinutes: Int,
    val completedAtMs: Long,
    val profileUsed: String
) {
    fun toDomain(): FocusSessionRecord = FocusSessionRecord(
        id = id,
        durationMinutes = durationMinutes,
        completedAtMs = completedAtMs,
        profileUsed = runCatching { ProtectionProfile.valueOf(profileUsed) }.getOrDefault(ProtectionProfile.BALANCED)
    )

    companion object {
        fun fromDomain(record: FocusSessionRecord): FocusSessionEntity = FocusSessionEntity(
            id = record.id,
            durationMinutes = record.durationMinutes,
            completedAtMs = record.completedAtMs,
            profileUsed = record.profileUsed.name
        )
    }
}

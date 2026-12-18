package com.example.data.local.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface DnsRuleDao {
    @Query("SELECT * FROM dns_rules ORDER BY listType ASC, createdAtMs DESC")
    fun observeAllRules(): Flow<List<DnsRuleEntity>>

    @Query("SELECT COUNT(*) FROM dns_rules")
    suspend fun getRuleCount(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRule(rule: DnsRuleEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(rules: List<DnsRuleEntity>)

    @Query("UPDATE dns_rules SET isEnabled = :enabled WHERE id = :ruleId")
    suspend fun setRuleEnabled(ruleId: Long, enabled: Boolean)

    @Query("UPDATE dns_rules SET hitCount = hitCount + 1 WHERE id = :ruleId")
    suspend fun incrementHitCount(ruleId: Long)

    @Query("DELETE FROM dns_rules WHERE id = :ruleId")
    suspend fun deleteRule(ruleId: Long)
}

@Dao
interface AuditEventDao {
    @Query("SELECT * FROM audit_events ORDER BY timestampMs DESC LIMIT 250")
    fun observeEvents(): Flow<List<AuditEventEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEvent(event: AuditEventEntity): Long

    @Query("DELETE FROM audit_events")
    suspend fun clearAll()
}

@Dao
interface FocusSessionDao {
    @Query("SELECT * FROM focus_sessions ORDER BY completedAtMs DESC")
    fun observeSessions(): Flow<List<FocusSessionEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSession(session: FocusSessionEntity): Long
}

package com.example.data.remote

import android.content.Context
import com.example.R
import com.example.domain.model.OverlayMode
import com.example.domain.model.ProtectionProfile
import com.example.domain.model.RuleCategory
import com.example.domain.model.RuleListType
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

interface CloudSyncRepository {
    fun observeCloudRules(userId: String): Flow<List<CloudDnsRule>>
    fun observeCloudFocusSessions(userId: String): Flow<List<CloudFocusSession>>
    fun observeCloudShieldProfile(userId: String): Flow<CloudShieldProfile?>
    suspend fun addCloudRule(domain: String, listType: RuleListType, category: RuleCategory): Result<Unit>
    suspend fun updateCloudRule(ruleId: String, ruleEnabled: Boolean): Result<Unit>
    suspend fun deleteCloudRule(ruleId: String): Result<Unit>
    suspend fun logCloudFocusSession(durationMinutes: Int, profileUsed: ProtectionProfile): Result<Unit>
    suspend fun saveCloudShieldProfile(
        activeProfile: ProtectionProfile,
        sensitivityThreshold: Float,
        overlayMode: OverlayMode,
        cooldownMinutes: Int
    ): Result<Unit>
}

class AegisFirestoreRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) : CloudSyncRepository {

    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    override fun observeCloudRules(userId: String): Flow<List<CloudDnsRule>> = flow {
        val path = "users/$userId/dns_rules"
        emitAll(
            db.collection("users").document(userId).collection("dns_rules")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        CloudDnsRule::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    override fun observeCloudFocusSessions(userId: String): Flow<List<CloudFocusSession>> = flow {
        val path = "users/$userId/focus_sessions"
        emitAll(
            db.collection("users").document(userId).collection("focus_sessions")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        CloudFocusSession::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    override fun observeCloudShieldProfile(userId: String): Flow<CloudShieldProfile?> = flow {
        val path = "users/$userId/shield_profile/$PROFILE_DOC_ID"
        emitAll(
            db.collection("users").document(userId)
                .collection("shield_profile").document(PROFILE_DOC_ID)
                .snapshots()
                .map { snapshot ->
                    if (snapshot.exists()) {
                        snapshot.toObject(
                            CloudShieldProfile::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )
                    } else {
                        null
                    }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(exceptionToLog, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    override suspend fun addCloudRule(
        domain: String,
        listType: RuleListType,
        category: RuleCategory
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/dns_rules"
        return try {
            val uid = requireUserId()
            val cleanDomain = domain.trim().lowercase()
            require(cleanDomain.length in 3..253) { "Domain must be between 3 and 253 characters." }

            val docId = safeRuleDocumentId(cleanDomain, listType)
            val docRef = db.collection("users").document(uid).collection("dns_rules").document(docId)
            docPath = docRef.path

            val existingSnap = docRef.get().await()
            if (existingSnap.exists()) {
                docRef.update(
                    mapOf(
                        "ruleEnabled" to true,
                        "category" to category.name,
                        "listType" to listType.name,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                val payload = mapOf(
                    "userId" to uid,
                    "domain" to cleanDomain,
                    "listType" to listType.name,
                    "category" to category.name,
                    "ruleEnabled" to true,
                    "hitCount" to 0L,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    override suspend fun updateCloudRule(ruleId: String, ruleEnabled: Boolean): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/dns_rules/$ruleId"
        return try {
            val uid = requireUserId()
            require(ruleId.isNotBlank() && ruleId.length <= 128) { "Invalid rule ID." }
            val docRef = db.collection("users").document(uid).collection("dns_rules").document(ruleId)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "ruleEnabled" to ruleEnabled,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    override suspend fun deleteCloudRule(ruleId: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/dns_rules/$ruleId"
        return try {
            val uid = requireUserId()
            require(ruleId.isNotBlank()) { "Invalid rule ID." }
            val docRef = db.collection("users").document(uid).collection("dns_rules").document(ruleId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    override suspend fun logCloudFocusSession(
        durationMinutes: Int,
        profileUsed: ProtectionProfile
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/focus_sessions"
        return try {
            val uid = requireUserId()
            val boundedMinutes = durationMinutes.coerceIn(1, 240)
            val docRef = db.collection("users").document(uid).collection("focus_sessions").document()
            docPath = docRef.path
            val payload = mapOf(
                "userId" to uid,
                "durationMinutes" to boundedMinutes.toLong(),
                "profileUsed" to profileUsed.name,
                "createdAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    override suspend fun saveCloudShieldProfile(
        activeProfile: ProtectionProfile,
        sensitivityThreshold: Float,
        overlayMode: OverlayMode,
        cooldownMinutes: Int
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/shield_profile/$PROFILE_DOC_ID"
        return try {
            val uid = requireUserId()
            val boundedThreshold = sensitivityThreshold.toDouble().coerceIn(0.25, 0.95)
            val boundedCooldown = cooldownMinutes.coerceIn(5, 120).toLong()
            val docRef = db.collection("users").document(uid)
                .collection("shield_profile").document(PROFILE_DOC_ID)
            docPath = docRef.path

            val snap = docRef.get().await()
            if (snap.exists()) {
                docRef.update(
                    mapOf(
                        "activeProfile" to activeProfile.name,
                        "sensitivityThreshold" to boundedThreshold,
                        "overlayMode" to overlayMode.name,
                        "cooldownMinutes" to boundedCooldown,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                docRef.set(
                    mapOf(
                        "userId" to uid,
                        "activeProfile" to activeProfile.name,
                        "sensitivityThreshold" to boundedThreshold,
                        "overlayMode" to overlayMode.name,
                        "cooldownMinutes" to boundedCooldown,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    companion object {
        const val PROFILE_DOC_ID = "config"

        fun safeRuleDocumentId(domain: String, listType: RuleListType): String {
            val sanitized = domain.lowercase().replace(Regex("[^a-z0-9_\\-]"), "_")
            val prefix = if (listType == RuleListType.ALLOWLIST) "allow_" else "block_"
            return (prefix + sanitized).take(128)
        }
    }
}

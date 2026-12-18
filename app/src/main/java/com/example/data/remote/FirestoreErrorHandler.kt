package com.example.data.remote

import android.util.Log
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import org.json.JSONObject

enum class OperationType(val value: String) {
    CREATE("create"),
    UPDATE("update"),
    DELETE("delete"),
    LIST("list"),
    GET("get"),
    WRITE("write")
}

fun handleFirestoreError(
    exception: Throwable,
    operationType: OperationType,
    @Suppress("UNUSED_PARAMETER") path: String?
): String {
    val causes = generateSequence(exception) { it.cause }
    val rootError = causes.firstOrNull { it is FirebaseFirestoreException }
        ?: causes.firstOrNull { it !is CancellationException }
        ?: exception

    val errorInfoJson = JSONObject().apply {
        put("errorType", rootError::class.java.simpleName)
        put("operationType", operationType.value)
        if (rootError is FirebaseFirestoreException) {
            put("firestoreCode", rootError.code.name)
        }
    }

    val safeDiagnostic = errorInfoJson.toString()
    Log.e("FirestoreError", "Firestore operation failed: $safeDiagnostic")
    return safeDiagnostic
}

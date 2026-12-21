package com.example.dhanno.firebase

import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import org.json.JSONArray
import org.json.JSONObject

enum class OperationType {
    CREATE,
    UPDATE,
    DELETE,
    LIST,
    GET,
    WRITE,
}

/**
 * Structured JSON logger for Firestore errors with auth context (never leaks tokens or secrets).
 */
fun handleFirestoreError(exception: Exception, operationType: OperationType, path: String) {
    val currentUser = try {
        Firebase.auth.currentUser
    } catch (_: Exception) {
        null
    }

    val providerArray = JSONArray()
    currentUser?.providerData?.forEach { info ->
        providerArray.put(
            JSONObject().apply {
                put("providerId", info.providerId)
            },
        )
    }

    val payload = JSONObject().apply {
        put("error", exception.localizedMessage ?: exception.message ?: exception.javaClass.simpleName)
        put("operationType", operationType.name)
        put("path", path)
        put(
            "authInfo",
            JSONObject().apply {
                put("userId", currentUser?.uid ?: JSONObject.NULL)
                put("providerCount", providerArray.length())
                put("providers", providerArray)
            },
        )
    }
    Log.e("FirestoreError", payload.toString(), exception)
}

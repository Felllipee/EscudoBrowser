package com.example.data

import android.util.Log
import com.google.firebase.auth.FirebaseAuth
import org.json.JSONArray
import org.json.JSONObject

enum class OperationType {
    CREATE, UPDATE, DELETE, GET, LIST, WRITE
}

fun handleFirestoreError(
    error: Exception,
    operationType: OperationType,
    path: String?
) {
    val auth = FirebaseAuth.getInstance()
    val currentUser = auth.currentUser

    val providerDataJson = JSONArray()
    currentUser?.providerData?.forEach { profile ->
        providerDataJson.put(
            JSONObject().apply {
                put("providerId", profile.providerId)
                put("displayName", profile.displayName)
                put("photoUrl", profile.photoUrl?.toString())
            }
        )
    }

    val errorJson = JSONObject().apply {
        put("error", error.localizedMessage ?: error.toString())
        put("operationType", operationType.name)
        put("path", path ?: "")
        put(
            "authInfo",
            JSONObject().apply {
                put("userId", currentUser?.uid)
                put("emailVerified", currentUser?.isEmailVerified)
                put("isAnonymous", currentUser?.isAnonymous)
                put("tenantId", currentUser?.tenantId)
                put("providerInfo", providerDataJson)
            }
        )
    }

    Log.e("FirestoreError", "Firestore Error: ${errorJson.toString(2)}", error)
}

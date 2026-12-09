package com.example.cloud

import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestoreException

enum class OperationType {
    CREATE,
    UPDATE,
    DELETE,
    LIST,
    GET,
    WRITE
}

fun handleFirestoreError(
    error: Exception,
    operationType: OperationType,
    path: String?
) {
    val user = runCatching { Firebase.auth.currentUser }.getOrNull()
    val code = (error as? FirebaseFirestoreException)?.code?.name ?: error::class.java.simpleName
    val payload = buildString {
        append('{')
        append("\"error\":\"").append((error.message ?: "Unknown Firestore error").replace("\"", "'")).append("\",")
        append("\"code\":\"").append(code).append("\",")
        append("\"operationType\":\"").append(operationType.name.lowercase()).append("\",")
        append("\"path\":\"").append(path ?: "unknown").append("\",")
        append("\"authInfo\":{")
        append("\"userId\":").append(user?.uid?.let { "\"$it\"" } ?: "null").append(',')
        append("\"email\":").append(user?.email?.let { "\"$it\"" } ?: "null").append(',')
        append("\"isSignedIn\":").append(user != null)
        append("}}")
    }
    Log.e("FirestoreErrorHandler", "Firestore Error: $payload", error)
}

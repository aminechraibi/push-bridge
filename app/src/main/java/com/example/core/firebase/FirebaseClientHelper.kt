package com.example.core.firebase

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

data class FirebaseDiagnostics(
  val isConfigured: Boolean,
  val projectId: String,
  val senderId: String,
  val applicationId: String,
  val maskedApiKey: String,
)

object FirebaseClientHelper {
  fun readDiagnostics(context: Context): FirebaseDiagnostics {
    val app =
      FirebaseApp.getApps(context).firstOrNull()
        ?: runCatching { FirebaseApp.initializeApp(context) }.getOrNull()
    if (app == null) {
      return FirebaseDiagnostics(
        isConfigured = false,
        projectId = "",
        senderId = "",
        applicationId = "",
        maskedApiKey = "",
      )
    }
    val opts = app.options
    val apiKey = opts.apiKey
    val maskedKey =
      if (apiKey.length > 8) "${apiKey.take(4)}…${apiKey.takeLast(4)}"
      else if (apiKey.isNotBlank()) "••••"
      else ""
    return FirebaseDiagnostics(
      isConfigured = !opts.projectId.isNullOrBlank() && !opts.applicationId.isNullOrBlank(),
      projectId = opts.projectId.orEmpty(),
      senderId = opts.gcmSenderId.orEmpty(),
      applicationId = opts.applicationId,
      maskedApiKey = maskedKey,
    )
  }

  suspend fun fetchFcmToken(context: Context): Result<String> {
    val diag = readDiagnostics(context)
    if (!diag.isConfigured) {
      return Result.failure(
        IllegalStateException("Firebase client config (google-services.json) is missing.")
      )
    }
    return suspendCancellableCoroutine { cont ->
      FirebaseMessaging.getInstance()
        .token
        .addOnSuccessListener { token ->
          if (cont.isActive) {
            if (token.isNullOrBlank()) {
              cont.resume(Result.failure(IllegalStateException("Empty FCM token returned")))
            } else {
              cont.resume(Result.success(token))
            }
          }
        }
        .addOnFailureListener { error ->
          if (cont.isActive) cont.resume(Result.failure(error))
        }
    }
  }
}

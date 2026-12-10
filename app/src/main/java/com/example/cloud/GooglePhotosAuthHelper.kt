package com.example.cloud

import android.accounts.Account
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.util.Log
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await

const val GOOGLE_PHOTOS_PICKER_SCOPE =
    "https://www.googleapis.com/auth/photospicker.mediaitems.readonly"

private const val GPHOTOS_AUTH_TAG = "GooglePhotosAuth"
private const val PREFS_NAME = "google_photos_link_prefs"

sealed interface GooglePhotosAuthOutcome {
    data class Authorized(val accessToken: String) : GooglePhotosAuthOutcome
    data class NeedsResolution(val intentSender: IntentSender) : GooglePhotosAuthOutcome
    data object Cancelled : GooglePhotosAuthOutcome
    data class Error(val message: String) : GooglePhotosAuthOutcome
}

data class GooglePhotosLinkStatus(
    val isLinked: Boolean = false,
    val linkedEmail: String? = null,
    val importedPhotosCount: Int = 0,
    val lastSyncedAtMillis: Long = 0L
)

object GooglePhotosLinkPrefs {
    fun read(context: Context, accountKey: String): GooglePhotosLinkStatus {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val prefix = safeKey(accountKey)
        return GooglePhotosLinkStatus(
            isLinked = prefs.getBoolean("${prefix}_linked", false),
            linkedEmail = prefs.getString("${prefix}_email", null),
            importedPhotosCount = prefs.getInt("${prefix}_count", 0),
            lastSyncedAtMillis = prefs.getLong("${prefix}_synced_at", 0L)
        )
    }

    fun markLinked(
        context: Context,
        accountKey: String,
        email: String?,
        addedPhotosCount: Int = 0
    ): GooglePhotosLinkStatus {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val prefix = safeKey(accountKey)
        val updatedCount = prefs.getInt("${prefix}_count", 0) + addedPhotosCount.coerceAtLeast(0)
        val now = if (addedPhotosCount > 0) System.currentTimeMillis() else prefs.getLong("${prefix}_synced_at", 0L)
        val resolvedEmail = email?.takeIf { it.isNotBlank() } ?: prefs.getString("${prefix}_email", null)
        prefs.edit()
            .putBoolean("${prefix}_linked", true)
            .putString("${prefix}_email", resolvedEmail)
            .putInt("${prefix}_count", updatedCount)
            .putLong("${prefix}_synced_at", now)
            .apply()
        return GooglePhotosLinkStatus(
            isLinked = true,
            linkedEmail = resolvedEmail,
            importedPhotosCount = updatedCount,
            lastSyncedAtMillis = now
        )
    }

    fun clear(context: Context, accountKey: String): GooglePhotosLinkStatus {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val prefix = safeKey(accountKey)
        prefs.edit()
            .remove("${prefix}_linked")
            .remove("${prefix}_email")
            .remove("${prefix}_count")
            .remove("${prefix}_synced_at")
            .apply()
        return GooglePhotosLinkStatus()
    }

    private fun safeKey(raw: String): String =
        raw.ifBlank { "default" }.replace(Regex("[^a-zA-Z0-9_-]"), "_")
}

suspend fun requestGooglePhotosAuthorization(
    context: Context,
    accountEmail: String?
): GooglePhotosAuthOutcome {
    return try {
        val requestBuilder = AuthorizationRequest.Builder()
            .setRequestedScopes(listOf(Scope(GOOGLE_PHOTOS_PICKER_SCOPE)))
        if (!accountEmail.isNullOrBlank()) {
            requestBuilder.setAccount(Account(accountEmail, "com.google"))
        }
        val result = Identity.getAuthorizationClient(context)
            .authorize(requestBuilder.build())
            .await()

        when {
            result.hasResolution() -> {
                val pending = result.pendingIntent
                if (pending != null) {
                    GooglePhotosAuthOutcome.NeedsResolution(pending.intentSender)
                } else {
                    GooglePhotosAuthOutcome.Error("Google Photos consent dialog could not be opened.")
                }
            }
            !result.accessToken.isNullOrBlank() -> {
                GooglePhotosAuthOutcome.Authorized(result.accessToken!!)
            }
            else -> {
                GooglePhotosAuthOutcome.Error("No Google Photos access token returned.")
            }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: ApiException) {
        Log.w(GPHOTOS_AUTH_TAG, "AuthorizationClient ApiException code=${e.statusCode}", e)
        when (e.statusCode) {
            CommonStatusCodes.CANCELED, 16 -> GooglePhotosAuthOutcome.Cancelled
            CommonStatusCodes.DEVELOPER_ERROR -> GooglePhotosAuthOutcome.Error(
                "Google Photos OAuth client is not configured for this app signature yet."
            )
            else -> GooglePhotosAuthOutcome.Error(
                e.localizedMessage ?: "Google Photos authorization failed (${e.statusCode})."
            )
        }
    } catch (e: Exception) {
        Log.e(GPHOTOS_AUTH_TAG, "Unexpected Google Photos auth error", e)
        GooglePhotosAuthOutcome.Error(
            e.localizedMessage ?: "Could not connect to Google Photos."
        )
    }
}

fun extractGooglePhotosAuthFromIntent(
    context: Context,
    data: Intent?
): GooglePhotosAuthOutcome {
    if (data == null) return GooglePhotosAuthOutcome.Cancelled
    return try {
        val result = Identity.getAuthorizationClient(context)
            .getAuthorizationResultFromIntent(data)
        val token = result.accessToken
        if (!token.isNullOrBlank()) {
            GooglePhotosAuthOutcome.Authorized(token)
        } else {
            GooglePhotosAuthOutcome.Error("Google Photos access was not granted.")
        }
    } catch (e: ApiException) {
        Log.w(GPHOTOS_AUTH_TAG, "Intent extraction ApiException code=${e.statusCode}", e)
        if (e.statusCode == CommonStatusCodes.CANCELED || e.statusCode == 16) {
            GooglePhotosAuthOutcome.Cancelled
        } else {
            GooglePhotosAuthOutcome.Error(
                e.localizedMessage ?: "Google Photos authorization failed (${e.statusCode})."
            )
        }
    } catch (e: Exception) {
        Log.e(GPHOTOS_AUTH_TAG, "Failed extracting Google Photos token", e)
        GooglePhotosAuthOutcome.Error(
            e.localizedMessage ?: "Failed to read Google Photos permission result."
        )
    }
}

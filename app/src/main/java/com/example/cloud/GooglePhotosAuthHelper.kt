package com.example.cloud

import android.accounts.Account
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.util.Log
import com.example.auth.findActivity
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
    hostContext: Context,
    accountEmail: String?
): GooglePhotosAuthOutcome {
    val activity = hostContext.findActivity()
    val client = if (activity != null) {
        Identity.getAuthorizationClient(activity)
    } else {
        Identity.getAuthorizationClient(hostContext)
    }
    return try {
        val requestBuilder = AuthorizationRequest.Builder()
            .setRequestedScopes(listOf(Scope(GOOGLE_PHOTOS_PICKER_SCOPE)))
        if (!accountEmail.isNullOrBlank()) {
            requestBuilder.setAccount(Account(accountEmail, "com.google"))
        }
        val result = client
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
        mapApiExceptionToOutcome(e, "authorize")
    } catch (e: Exception) {
        Log.e(GPHOTOS_AUTH_TAG, "Unexpected Google Photos auth error", e)
        GooglePhotosAuthOutcome.Error(
            e.localizedMessage ?: "Could not connect to Google Photos."
        )
    }
}

fun extractGooglePhotosAuthFromIntent(
    hostContext: Context,
    resultCode: Int,
    data: Intent?
): GooglePhotosAuthOutcome {
    if (data == null) {
        return if (resultCode == Activity.RESULT_CANCELED) {
            GooglePhotosAuthOutcome.Cancelled
        } else {
            GooglePhotosAuthOutcome.Error("Google Photos permission returned no result ($resultCode).")
        }
    }

    val activity = hostContext.findActivity()
    val client = if (activity != null) {
        Identity.getAuthorizationClient(activity)
    } else {
        Identity.getAuthorizationClient(hostContext)
    }

    return try {
        val result = client.getAuthorizationResultFromIntent(data)
        val token = result.accessToken
        if (!token.isNullOrBlank()) {
            GooglePhotosAuthOutcome.Authorized(token)
        } else if (resultCode != Activity.RESULT_OK) {
            GooglePhotosAuthOutcome.Cancelled
        } else {
            GooglePhotosAuthOutcome.Error("Google Photos access was not granted.")
        }
    } catch (e: ApiException) {
        mapApiExceptionToOutcome(e, "intentResult=$resultCode")
    } catch (e: Exception) {
        Log.e(GPHOTOS_AUTH_TAG, "Failed extracting Google Photos token", e)
        if (resultCode == Activity.RESULT_CANCELED) {
            GooglePhotosAuthOutcome.Cancelled
        } else {
            GooglePhotosAuthOutcome.Error(
                e.localizedMessage ?: "Failed to read Google Photos permission result."
            )
        }
    }
}

private fun mapApiExceptionToOutcome(e: ApiException, phase: String): GooglePhotosAuthOutcome {
    Log.w(GPHOTOS_AUTH_TAG, "AuthorizationClient ApiException ($phase) code=${e.statusCode}: ${e.statusMessage}", e)
    return when (e.statusCode) {
        CommonStatusCodes.CANCELED, 16 -> GooglePhotosAuthOutcome.Cancelled
        CommonStatusCodes.DEVELOPER_ERROR -> GooglePhotosAuthOutcome.Error(
            "OAuth configuration mismatch (DEVELOPER_ERROR 10). Check app signing SHA-1 in Google Cloud."
        )
        CommonStatusCodes.NETWORK_ERROR -> GooglePhotosAuthOutcome.Error(
            "Network error while connecting to Google Photos. Check your internet connection."
        )
        CommonStatusCodes.SIGN_IN_REQUIRED -> GooglePhotosAuthOutcome.Error(
            "Please sign in with your Google account on this device and try again."
        )
        12500 -> GooglePhotosAuthOutcome.Error(
            "Google OAuth consent failed (12500). Verify Google Photos scope & test user access."
        )
        else -> GooglePhotosAuthOutcome.Error(
            "Google Photos authorization error (${e.statusCode}): ${e.statusMessage ?: e.localizedMessage ?: "Unknown"}"
        )
    }
}

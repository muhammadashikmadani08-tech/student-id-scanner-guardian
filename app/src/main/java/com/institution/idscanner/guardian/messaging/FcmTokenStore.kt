package com.institution.idscanner.guardian.messaging

import android.content.Context

/**
 * Stores the latest FCM token locally so a token refresh is not lost.
 * The authoritative registration happens in GuardianViewModel, which
 * reads FirebaseMessaging.getInstance().token after authorization and
 * writes it to the guardian link with arrayUnion. This store is the
 * fallback read by [GuardianMessagingService.onNewToken]: a refreshed
 * token is picked up again on the next app start / login, when the
 * ViewModel re-registers the current token.
 */
object FcmTokenStore {
    private const val PREFS = "guardian_fcm"
    private const val KEY_TOKEN = "fcm_token"

    fun save(context: Context, token: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_TOKEN, token).apply()
    }

    fun load(context: Context): String? {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_TOKEN, null)
    }
}

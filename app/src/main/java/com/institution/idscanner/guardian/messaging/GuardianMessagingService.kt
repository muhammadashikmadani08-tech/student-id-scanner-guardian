package com.institution.idscanner.guardian.messaging

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.institution.idscanner.guardian.MainActivity
import com.institution.idscanner.guardian.R

/**
 * Receives FCM messages for the guardian app.
 *
 * The Cloud Function (functions/index.js) is the primary writer of the
 * notification history: on every new attendance record it sends the FCM
 * message AND writes users/{uid}/notifications/{autoId}. This service
 * handles the message on the device for completeness:
 *  - data messages (the function sends data + notification payloads):
 *    writes the same history document (same fields) so the in-app
 *    history list shows the notification even if the function's write
 *    and the device delivery race, and shows a system notification
 *    when the app is in the foreground (Firebase shows notification
 *    payloads automatically only when the app is backgrounded).
 *  - The history write is best-effort and de-duplicated only by the
 *    function's write: if both the function and this service write,
 *    two history entries can appear for one attendance event. The
 *    function is the source of truth; this client-side write exists so
 *    the history still updates when a message is delivered directly.
 *    If duplicates ever appear, remove the client-side write here and
 *    keep only the function (see README-GUARDIAN.md).
 *
 * Expected data payload keys from the function: ownerUid, studentId,
 * title, body. Without ownerUid/studentId the history write is
 * skipped (a system notification is still shown from the notification
 * payload, if present).
 */
class GuardianMessagingService : FirebaseMessagingService() {

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        FcmTokenStore.save(this, token)
        // Re-registration to the guardian link happens in
        // GuardianViewModel on the next start/login (it reads the
        // current token from FirebaseMessaging). Nothing else is done
        // here: the link documents must only be written for a verified,
        // authorized guardian, which this service cannot prove alone.
        Log.d(TAG, "FCM token refreshed; stored locally for next login.")
    }

    override fun onMessageReceived(message: RemoteMessage) {
        super.onMessageReceived(message)
        val data = message.data
        val title = data["title"] ?: message.notification?.title ?: "হাজিরা"
        val body = data["body"] ?: message.notification?.body ?: return
        val ownerUid = data["ownerUid"]
        val studentId = data["studentId"]

        if (ownerUid != null && studentId != null) {
            writeHistory(ownerUid, studentId, title, body)
        }
        showNotification(title, body)
    }

    private fun writeHistory(ownerUid: String, studentId: String, title: String, body: String) {
        try {
            FirebaseFirestore.getInstance()
                .collection("users").document(ownerUid)
                .collection("notifications")
                .add(
                    mapOf(
                        "studentId" to studentId,
                        "title" to title,
                        "body" to body,
                        "sentAt" to FieldValue.serverTimestamp()
                    )
                )
        } catch (e: Exception) {
            Log.w(TAG, "Could not write notification history", e)
        }
    }

    private fun showNotification(title: String, body: String) {
        createChannel()
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }
        val pendingIntent = PendingIntent.getActivity(
            this, 0, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(NOTIFICATION_ID, notification)
    }

    companion object {
        const val CHANNEL_ID = "guardian_attendance"
        private const val NOTIFICATION_ID = 1001
        private const val TAG = "GuardianMessaging"

        /** Creates the notification channel (no-op below Android 8). */
        fun createChannel(context: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
            val manager =
                context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (manager.getNotificationChannel(CHANNEL_ID) != null) return
            val channel = NotificationChannel(
                CHANNEL_ID,
                "হাজিরা নোটিফিকেশন",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply { description = "সন্তানের হাজিরার নোটিফিকেশন" }
            manager.createNotificationChannel(channel)
        }
    }

    private fun createChannel() = createChannel(this)
}

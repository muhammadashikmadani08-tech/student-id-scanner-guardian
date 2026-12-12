package com.institution.idscanner.guardian.messaging

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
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
 * The sender is the PHP push endpoint (fcm-push/notify.php on the
 * madrasa's hosting — no Blaze / Cloud Functions): on every
 * attendance/dismissal scan the scanner app tells the endpoint, which
 * sends the FCM message (data + notification payloads) to the tokens
 * stored on the guardian link. This service handles the message on
 * the device:
 *  - data messages: writes the history document (same fields) so
 *    the in-app history list shows the notification. The PHP
 *    endpoint itself never writes history — this client-side write
 *    is the only one — so a duplicate entry can only appear if FCM
 *    delivers the same message twice, which is rare.
 *
 * Expected data payload keys from the endpoint: ownerUid, studentId,
 * event, title, body. Without ownerUid/studentId the history write is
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
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION))
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(NOTIFICATION_ID, notification)
    }

    companion object {
        // New channel ID for v1.7: Android never applies new
        // importance/sound settings to an already-created channel,
        // so a new ID guarantees the sound channel is created fresh
        // on phones that already ran v1.5/v1.6. The old silent
        // channel is deleted in createChannel() below.
        const val CHANNEL_ID = "guardian_attendance_sound"
        private const val NOTIFICATION_ID = 1001
        private const val TAG = "GuardianMessaging"

        /** Creates the notification channel (no-op below Android 8). */
        fun createChannel(context: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
            val manager =
                context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            // Remove the old v1.5/v1.6 channel, which was created
            // without an explicit sound, so it no longer appears.
            manager.deleteNotificationChannel("guardian_attendance")
            if (manager.getNotificationChannel(CHANNEL_ID) != null) return
            val soundUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            val audioAttributes = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            val channel = NotificationChannel(
                CHANNEL_ID,
                "হাজিরা নোটিফিকেশন",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "সন্তানের হাজিরার নোটিফিকেশন"
                setSound(soundUri, audioAttributes)
            }
            manager.createNotificationChannel(channel)
        }
    }

    private fun createChannel() = createChannel(this)
}

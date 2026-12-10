package com.institution.idscanner.guardian.widget

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Color
import com.institution.idscanner.guardian.data.AttendanceStatus
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * State rendered by the home-screen widget. Everything the widget shows
 * comes from one successful background refresh; the provider renders
 * this cached state immediately, and [WidgetRefreshWorker] replaces
 * it on every periodic run.
 *
 * [message] is non-null only for empty states (not signed in / no
 * linked student): the widget then shows the message instead of the
 * rows. [feeText] is null when the linked student has no fee records
 * at all — the fee row is hidden rather than guessed.
 */
data class WidgetState(
    val studentName: String = "",
    val studentClass: String = "",
    val attendanceText: String = "",
    val attendanceColor: Int = Color.DKGRAY,
    val dismissalText: String = "",
    val dismissalColor: Int = Color.DKGRAY,
    val feeText: String? = null,
    val feeColor: Int = Color.DKGRAY,
    val updatedText: String = "",
    val message: String? = null
)

/** SharedPreferences store for the last good widget state. */
object WidgetStore {

    private const val PREFS = "guardian_widget_prefs"
    private const val KEY_NAME = "student_name"
    private const val KEY_CLASS = "student_class"
    private const val KEY_ATT_TEXT = "attendance_text"
    private const val KEY_ATT_COLOR = "attendance_color"
    private const val KEY_DIS_TEXT = "dismissal_text"
    private const val KEY_DIS_COLOR = "dismissal_color"
    private const val KEY_FEE_TEXT = "fee_text"
    private const val KEY_FEE_HAS = "fee_has"
    private const val KEY_FEE_COLOR = "fee_color"
    private const val KEY_UPDATED = "updated_text"
    private const val KEY_MESSAGE = "message"
    private const val KEY_MESSAGE_HAS = "message_has"

    private fun prefs(context: Context): SharedPreferences =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun save(context: Context, state: WidgetState) {
        prefs(context).edit()
            .putString(KEY_NAME, state.studentName)
            .putString(KEY_CLASS, state.studentClass)
            .putString(KEY_ATT_TEXT, state.attendanceText)
            .putInt(KEY_ATT_COLOR, state.attendanceColor)
            .putString(KEY_DIS_TEXT, state.dismissalText)
            .putInt(KEY_DIS_COLOR, state.dismissalColor)
            .putBoolean(KEY_FEE_HAS, state.feeText != null)
            .putString(KEY_FEE_TEXT, state.feeText.orEmpty())
            .putInt(KEY_FEE_COLOR, state.feeColor)
            .putString(KEY_UPDATED, state.updatedText)
            .putBoolean(KEY_MESSAGE_HAS, state.message != null)
            .putString(KEY_MESSAGE, state.message.orEmpty())
            .apply()
    }

    /** Null when no refresh has ever stored a state. */
    fun load(context: Context): WidgetState? {
        val p = prefs(context)
        if (!p.contains(KEY_NAME) && !p.contains(KEY_MESSAGE)) return null
        return WidgetState(
            studentName = p.getString(KEY_NAME, "").orEmpty(),
            studentClass = p.getString(KEY_CLASS, "").orEmpty(),
            attendanceText = p.getString(KEY_ATT_TEXT, "").orEmpty(),
            attendanceColor = p.getInt(KEY_ATT_COLOR, Color.DKGRAY),
            dismissalText = p.getString(KEY_DIS_TEXT, "").orEmpty(),
            dismissalColor = p.getInt(KEY_DIS_COLOR, Color.DKGRAY),
            feeText = if (p.getBoolean(KEY_FEE_HAS, false)) {
                p.getString(KEY_FEE_TEXT, "").orEmpty()
            } else {
                null
            },
            feeColor = p.getInt(KEY_FEE_COLOR, Color.DKGRAY),
            updatedText = p.getString(KEY_UPDATED, "").orEmpty(),
            message = if (p.getBoolean(KEY_MESSAGE_HAS, false)) {
                p.getString(KEY_MESSAGE, "").orEmpty()
            } else {
                null
            }
        )
    }
}

/** Bengali digits, matching the fees screen's formatTaka. */
fun toBengaliDigits(text: String): String {
    val digits = "০১২৩৪৫৬৭৮৯"
    val out = StringBuilder(text.length)
    for (ch in text) {
        out.append(if (ch in '0'..'9') digits[ch - '0'] else ch)
    }
    return out.toString()
}

/** Taka amount without a trailing ".0": 500.0 -> "৫০০", 250.5 -> "২৫০.৫". */
fun formatTaka(amount: Double): String {
    val text = if (amount == amount.toLong().toDouble()) {
        amount.toLong().toString()
    } else {
        amount.toString().trimEnd('0').trimEnd('.')
    }
    return toBengaliDigits(text)
}

/** Scan time as "সকাল ৮:০৫" / "বিকেল ৩:২০", Asia/Dhaka, Bengali digits. */
fun formatScanTime(scannedAt: Long): String {
    val cal = Calendar.getInstance(AttendanceStatus.DHAKA_TZ)
        .apply { timeInMillis = scannedAt }
    val hour24 = cal.get(Calendar.HOUR_OF_DAY)
    val hour12 = when (val h = hour24 % 12) {
        0 -> 12
        else -> h
    }
    val minute = cal.get(Calendar.MINUTE)
    val time = "%d:%02d".format(Locale.US, hour12, minute)
    return "${AttendanceStatus.sessionLabel(scannedAt)} ${toBengaliDigits(time)}"
}

/** "আপডেট: সকাল ৮:০৫" stamp for the last successful refresh. */
fun formatUpdatedStamp(nowMillis: Long = System.currentTimeMillis()): String {
    val fmt = SimpleDateFormat("h:mm a", Locale.US).apply {
        timeZone = AttendanceStatus.DHAKA_TZ
    }
    val raw = fmt.format(Date(nowMillis))
    val label = if (Calendar.getInstance(AttendanceStatus.DHAKA_TZ)
            .apply { timeInMillis = nowMillis }
            .get(Calendar.HOUR_OF_DAY) < 12
    ) "সকাল" else "বিকেল"
    val timeOnly = raw.substringBefore(" ").let { toBengaliDigits(it) }
    return "আপডেট: $label $timeOnly"
}

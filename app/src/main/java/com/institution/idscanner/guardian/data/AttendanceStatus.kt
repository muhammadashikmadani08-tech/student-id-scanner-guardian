package com.institution.idscanner.guardian.data

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Attendance status rules — IDENTICAL to the scanner (cloud) app's
 * WeeklyAttendanceScreen and the web app's app.js. Do not change these
 * rules in one app without changing the others:
 *
 *  - a record for the date            -> present, with scan time and
 *                                        morning/afternoon label
 *  - a past date, or today at/after
 *    20:00, with no record            -> absent
 *  - anything else (today before
 *    20:00, or a future date, no
 *    record)                          -> pending ("এখনো বাকি")
 *
 * All dates are "yyyy-MM-dd" in Asia/Dhaka. The week runs Saturday to
 * Friday; weekOffset 0 is the current week.
 */
object AttendanceStatus {

    val DHAKA_TZ: TimeZone = TimeZone.getTimeZone("Asia/Dhaka")

    val DAY_NAMES = listOf(
        "শনিবার", "রবিবার", "সোমবার", "মঙ্গলবার", "বুধবার", "বৃহস্পতিবার", "শুক্রবার"
    )

    /** Exact footnote text used by the scanner app and the web app. */
    const val FOOTNOTE =
        "প্রতিদিন রাত ৮টার মধ্যে QR স্ক্যান করলে উপস্থিত হবে; স্ক্যান না হলে অনুপস্থিত দেখাবে।"

    const val ABSENT_HOUR = 20

    sealed class Status {
        data class Present(val scannedAt: Long) : Status()
        object Absent : Status()
        object Pending : Status()
    }

    data class WeekDay(
        val dayName: String,
        val dateMillis: Long,
        val dateString: String
    )

    fun statusFor(
        record: AttendanceRecord?,
        dateString: String,
        todayString: String,
        nowHour: Int
    ): Status = when {
        record != null -> Status.Present(record.scannedAt)
        dateString < todayString -> Status.Absent
        dateString == todayString && nowHour >= ABSENT_HOUR -> Status.Absent
        else -> Status.Pending
    }

    /** "সকাল" before noon (Dhaka), "বিকেল" from noon on — same as the scanner app. */
    fun sessionLabel(scannedAt: Long): String {
        val cal = Calendar.getInstance(DHAKA_TZ).apply { timeInMillis = scannedAt }
        return if (cal.get(Calendar.HOUR_OF_DAY) < 12) "সকাল" else "বিকেল"
    }

    fun dateString(millis: Long = System.currentTimeMillis()): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        fmt.timeZone = DHAKA_TZ
        return fmt.format(Date(millis))
    }

    fun nowHour(millis: Long = System.currentTimeMillis()): Int {
        return Calendar.getInstance(DHAKA_TZ).apply { timeInMillis = millis }
            .get(Calendar.HOUR_OF_DAY)
    }

    /** Saturday-first week days for [weekOffset] (0 = current week). */
    fun weekDays(weekOffset: Int): List<WeekDay> {
        val start = Calendar.getInstance(DHAKA_TZ)
        val back = (start.get(Calendar.DAY_OF_WEEK) - Calendar.SATURDAY + 7) % 7
        start.add(Calendar.DAY_OF_YEAR, -back + weekOffset * 7)
        return (0..6).map { i ->
            val day = (start.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, i) }
            WeekDay(
                dayName = DAY_NAMES[i],
                dateMillis = day.timeInMillis,
                dateString = dateString(day.timeInMillis)
            )
        }
    }

    fun timeFormat(): SimpleDateFormat =
        SimpleDateFormat("hh:mm a", Locale.getDefault()).apply { timeZone = DHAKA_TZ }

    fun dateFormat(): SimpleDateFormat =
        SimpleDateFormat("dd MMM yyyy", Locale.getDefault()).apply { timeZone = DHAKA_TZ }
}

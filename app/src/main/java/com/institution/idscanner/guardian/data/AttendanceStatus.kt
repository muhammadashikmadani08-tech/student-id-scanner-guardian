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

    /**
     * LATE RULE — change the cutoff in this ONE place only.
     * A scan whose Dhaka time is AFTER 08:00 counts as late:
     * 480 minutes = 8 * 60. Exactly 08:00 is NOT late.
     * The scan time comes from AttendanceRecord.scannedAt
     * (epoch milliseconds, confirmed field name in this repo's
     * attendance-reading code; the scanner app writes the same
     * field). See [isLate] / [minutesSinceMidnight].
     */
    const val LATE_CUTOFF_MINUTES = 480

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

    // ---- Bengali date display (Gregorian months, Bengali digits) ----

    val BENGALI_MONTHS = listOf(
        "জানুয়ারি", "ফেব্রুয়ারি", "মার্চ", "এপ্রিল", "মে", "জুন",
        "জুলাই", "আগস্ট", "সেপ্টেম্বর", "অক্টোবর", "নভেম্বর", "ডিসেম্বর"
    )

    private val BENGALI_DIGIT_MAP = mapOf(
        '0' to '০', '1' to '১', '2' to '২', '3' to '৩', '4' to '৪',
        '5' to '৫', '6' to '৬', '7' to '৭', '8' to '৮', '9' to '৯'
    )

    /** Converts ASCII digits in [text] to Bengali digits; other chars unchanged. */
    fun toBengaliDigits(text: String): String =
        text.map { BENGALI_DIGIT_MAP[it] ?: it }.joinToString("")

    /** Bengali day name (Saturday-first DAY_NAMES) for a "yyyy-MM-dd" date. */
    fun dayNameFor(dateString: String): String {
        return try {
            val parser = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = DHAKA_TZ }
            val date = parser.parse(dateString) ?: return ""
            val cal = Calendar.getInstance(DHAKA_TZ).apply { time = date }
            val index = (cal.get(Calendar.DAY_OF_WEEK) - Calendar.SATURDAY + 7) % 7
            DAY_NAMES[index]
        } catch (_: Exception) {
            ""
        }
    }

    /** "১ ডিসেম্বর ২০২৬" for a "yyyy-MM-dd" date; falls back to the raw string. */
    fun bengaliDateString(dateString: String): String {
        val parts = dateString.split("-")
        if (parts.size != 3) return dateString
        val year = parts[0].toIntOrNull() ?: return dateString
        val month = parts[1].toIntOrNull() ?: return dateString
        val day = parts[2].toIntOrNull() ?: return dateString
        if (month !in 1..12) return dateString
        return "${toBengaliDigits(day.toString())} ${BENGALI_MONTHS[month - 1]} ${toBengaliDigits(year.toString())}"
    }

    /** "ডিসেম্বর ২০২৬" for a (year, month) pair; month is 0-based (Calendar.JANUARY = 0). */
    fun bengaliMonthYear(year: Int, month: Int): String {
        if (month !in 0..11) return ""
        return "${BENGALI_MONTHS[month]} ${toBengaliDigits(year.toString())}"
    }

    /** Today's date as "১ ডিসেম্বর ২০২৬, মঙ্গলবার" (Dhaka). */
    fun bengaliTodayString(millis: Long = System.currentTimeMillis()): String {
        val today = dateString(millis)
        val dayName = dayNameFor(today)
        return if (dayName.isBlank()) bengaliDateString(today)
        else "${bengaliDateString(today)}, $dayName"
    }

    // ---- Late rule ----

    /** Minutes since midnight (Dhaka) for an epoch-millis scan time. */
    fun minutesSinceMidnight(scannedAt: Long): Int {
        val cal = Calendar.getInstance(DHAKA_TZ).apply { timeInMillis = scannedAt }
        return cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
    }

    /** True when the scan time is strictly after 08:00 (LATE_CUTOFF_MINUTES). */
    fun isLate(scannedAt: Long): Boolean = minutesSinceMidnight(scannedAt) > LATE_CUTOFF_MINUTES

    // ---- Monthly dashboard summary + calendar marks ----
    //
    // DEFINITION (used by the guardian dashboard, stated here so the
    // scanner app, web app and guardian app cannot drift apart):
    //  - A school day is a day that is NOT a Friday and NOT in the
    //    holidays collection. Holidays and Fridays never enter the
    //    denominator, even if a scan record exists for that day.
    //  - Present = a school day (on or before today) with an
    //    attendance record. Absent = a school day with no record
    //    that is already settled: a past date, or today at/after
    //    20:00 (ABSENT_HOUR, same rule as statusFor). Today before
    //    20:00 with no record is pending and counts as neither.
    //  - Percentage = present * 100 / (present + absent); 0 when
    //    present + absent == 0 (no settled school days yet).
    //  - Late = a present day whose scan time is after 08:00
    //    (LATE_CUTOFF_MINUTES). Holiday days = distinct holiday
    //    dates from the holidays collection inside the month
    //    (counted once even if the holiday falls on a Friday).

    data class MonthlySummary(
        val present: Int,
        val absent: Int,
        val holidayDays: Int,
        val late: Int,
        val percentage: Int
    )

    fun computeMonthlySummary(
        records: List<AttendanceRecord>,
        holidayDates: Set<String>,
        year: Int,
        month: Int,
        todayString: String,
        nowHour: Int
    ): MonthlySummary {
        val byDate = records.associateBy { it.date }
        val cal = Calendar.getInstance(DHAKA_TZ).apply {
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, month)
            set(Calendar.DAY_OF_MONTH, 1)
        }
        val daysInMonth = cal.getActualMaximum(Calendar.DAY_OF_MONTH)
        var present = 0
        var absent = 0
        var late = 0
        var holidayDays = 0
        for (day in 1..daysInMonth) {
            val dateStr = "%04d-%02d-%02d".format(Locale.US, year, month + 1, day)
            if (dateStr in holidayDates) holidayDays++
            val dayCal = Calendar.getInstance(DHAKA_TZ).apply {
                set(Calendar.YEAR, year)
                set(Calendar.MONTH, month)
                set(Calendar.DAY_OF_MONTH, day)
            }
            val isFriday = dayCal.get(Calendar.DAY_OF_WEEK) == Calendar.FRIDAY
            if (isFriday || dateStr in holidayDates) continue
            if (dateStr > todayString) continue
            val record = byDate[dateStr]
            if (record != null) {
                present++
                if (isLate(record.scannedAt)) late++
            } else {
                val settled = dateStr < todayString ||
                    (dateStr == todayString && nowHour >= ABSENT_HOUR)
                if (settled) absent++
            }
        }
        val denominator = present + absent
        val percentage = if (denominator == 0) 0 else present * 100 / denominator
        return MonthlySummary(present, absent, holidayDays, late, percentage)
    }

    /** Calendar mark for one day. PENDING = today before 20:00, no record. */
    enum class DayMark { PRESENT, ABSENT, HOLIDAY, PENDING, FUTURE }

    fun markFor(
        dateString: String,
        record: AttendanceRecord?,
        isHoliday: Boolean,
        isFriday: Boolean,
        todayString: String,
        nowHour: Int
    ): DayMark = when {
        dateString > todayString -> DayMark.FUTURE
        isHoliday || isFriday -> DayMark.HOLIDAY
        record != null -> DayMark.PRESENT
        dateString < todayString ||
            (dateString == todayString && nowHour >= ABSENT_HOUR) -> DayMark.ABSENT
        else -> DayMark.PENDING
    }

    /** Number of days in a (year, month) pair; month is 0-based. */
    fun daysInMonth(year: Int, month: Int): Int {
        val cal = Calendar.getInstance(DHAKA_TZ).apply {
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, month)
            set(Calendar.DAY_OF_MONTH, 1)
        }
        return cal.getActualMaximum(Calendar.DAY_OF_MONTH)
    }

    /** Saturday-first offset (0..6) of the 1st of the month, for calendar leading blanks. */
    fun firstDayOffset(year: Int, month: Int): Int {
        val cal = Calendar.getInstance(DHAKA_TZ).apply {
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, month)
            set(Calendar.DAY_OF_MONTH, 1)
        }
        return (cal.get(Calendar.DAY_OF_WEEK) - Calendar.SATURDAY + 7) % 7
    }
}

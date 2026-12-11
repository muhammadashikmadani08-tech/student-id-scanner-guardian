package com.institution.idscanner.guardian.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Assignment
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.Logout
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Today
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.institution.idscanner.guardian.data.AttendanceStatus
import com.institution.idscanner.guardian.ui.theme.AbsentRed
import com.institution.idscanner.guardian.ui.theme.Gold
import com.institution.idscanner.guardian.ui.theme.Grey700
import com.institution.idscanner.guardian.ui.theme.GuardianGreen
import com.institution.idscanner.guardian.ui.theme.GuardianGreenLight
import com.institution.idscanner.guardian.ui.theme.Ink
import com.institution.idscanner.guardian.ui.theme.PresentGreen
import java.util.Calendar
import java.util.Date

/**
 * Read-only guardian feature screens: home tile grid, attendance
 * dashboard + monthly calendar, exam routine, notices, homework,
 * class routine and fees. No add/edit/delete, no scan, no admin — every screen
 * only displays Firestore data for the linked student.
 *
 * ALL UI text is in Bengali. The home grid keeps the existing
 * destinations (same labels, same order as the bottom navigation)
 * and adds the new destinations as tiles in the same style.
 */

// ---------------------------------------------------------------- home grid

private data class HomeTile(
    val label: String,
    val icon: ImageVector,
    val route: String,
    val tint: Color
)

@Composable
fun HomeGridScreen(vm: GuardianViewModel, onNavigate: (String) -> Unit) {
    val selected by vm.selectedStudent.collectAsState()
    val institutionName by vm.institutionName.collectAsState()
    val linked = selected
    val ownerInstitutionName by remember(linked?.ownerUid) {
        vm.institutionNameFor(linked?.ownerUid.orEmpty())
    }.collectAsState(initial = "")
    val cardInstitutionName = ownerInstitutionName.ifBlank { institutionName }

    // Existing destinations first (bottom-navigation order, same
    // labels), then the new destinations — nothing removed or renamed.
    val tiles = listOf(
        HomeTile("আজকের হাজিরা", Icons.Filled.Today, "today", GuardianGreen),
        HomeTile("সাপ্তাহিক", Icons.Filled.DateRange, "week", GuardianGreenLight),
        HomeTile("ছুটি", Icons.Filled.Event, "holidays", PresentGreen),
        HomeTile("নোটিফিকেশন", Icons.Filled.Notifications, "notifications", Grey700),
        HomeTile("শিক্ষার্থীর হাজিরা", Icons.Filled.CheckCircle, "attendance", PresentGreen),
        HomeTile("পরীক্ষার রুটিন", Icons.Filled.MenuBook, "examRoutine", GuardianGreen),
        HomeTile("ক্লাস রুটিন", Icons.Filled.Schedule, "classRoutine", GuardianGreenLight),
        HomeTile("নোটিশ", Icons.Filled.Description, "notices", Gold),
        HomeTile("হোমওয়ার্ক", Icons.Filled.Assignment, "homework", PresentGreen),
        HomeTile("বেতন ও ফি", Icons.Filled.AccountBalanceWallet, "fees", Gold),
        HomeTile("ছুটির হাজিরা", Icons.Filled.Logout, "dismissal", GuardianGreenLight)
    )

    // LIVE attendance banner: today's attendance record for the
    // selected student, from the snapshot-listener flow — shown
    // ABOVE the dismissal banner below, in the same style, the
    // moment the scanner app records an attendance scan.
    val attendances by vm.selectedAttendance.collectAsState()
    val todayAttendance = remember(attendances) {
        attendances.firstOrNull { it.date == AttendanceStatus.dateString() }
    }

    // LIVE dismissal banner: today's dismissal record for the
    // selected student, from the snapshot-listener flow — it
    // appears/updates the moment the scanner app records a
    // dismissal scan, with no manual refresh.
    val dismissals by vm.selectedDismissals.collectAsState()
    val todayDismissal = remember(dismissals) {
        dismissals.firstOrNull { it.date == AttendanceStatus.dateString() }
    }
    val dismissalTimeFmt = remember { AttendanceStatus.timeFormat() }

    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        modifier = Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(span = { GridItemSpan(2) }) {
            Column {
                Text("হোম", style = MaterialTheme.typography.headlineMedium)
                Spacer(Modifier.height(8.dp))
                if (linked == null) {
                    EmptyStateText("কোনো ছাত্র সংযুক্ত নেই।")
                } else {
                    StudentHeaderCard(linked, cardInstitutionName)
                }
                if (linked != null && todayAttendance != null) {
                    Spacer(Modifier.height(12.dp))
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(14.dp)) {
                            Text(
                                "LIVE • উপস্থিত হয়েছে",
                                style = MaterialTheme.typography.titleMedium,
                                color = PresentGreen
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "${linked.student.name} • হাজিরার সময়: " +
                                    dismissalTimeFmt.format(Date(todayAttendance.scannedAt)),
                                style = MaterialTheme.typography.bodyLarge
                            )
                        }
                    }
                }
                if (linked != null && todayDismissal != null) {
                    Spacer(Modifier.height(12.dp))
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(14.dp)) {
                            Text(
                                "LIVE • মাদ্রাসা ছুটি হয়ে গেছে",
                                style = MaterialTheme.typography.titleMedium,
                                color = PresentGreen
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "${linked.student.name} • ছুটির সময়: " +
                                    dismissalTimeFmt.format(Date(todayDismissal.scannedAt)),
                                style = MaterialTheme.typography.bodyLarge
                            )
                        }
                    }
                }
                Spacer(Modifier.height(4.dp))
            }
        }
        items(tiles) { tile ->
            Card(
                onClick = { onNavigate(tile.route) },
                modifier = Modifier.fillMaxWidth().aspectRatio(1.15f),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            ) {
                Column(
                    Modifier.fillMaxSize().padding(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Surface(
                        modifier = Modifier.size(48.dp).clip(CircleShape),
                        color = tile.tint.copy(alpha = 0.16f)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                tile.icon,
                                contentDescription = null,
                                tint = if (tile.tint == Gold) Ink else tile.tint,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        tile.label,
                        style = MaterialTheme.typography.titleMedium,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}

// ------------------------------------------------------------- shared header

@Composable
private fun ScreenHeader(title: String, onBack: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) {
            Icon(Icons.Filled.ArrowBack, contentDescription = "ফিরে যান")
        }
        Text(title, style = MaterialTheme.typography.headlineMedium)
    }
    Spacer(Modifier.height(8.dp))
}

// ------------------------------------------- attendance dashboard + calendar

/**
 * Monthly attendance dashboard for the linked student: today's date
 * in Bengali, this-month summary (percentage ring value + present /
 * absent / holiday / late counts) and a monthly calendar.
 *
 * The summary follows AttendanceStatus.computeMonthlySummary: the
 * percentage is present*100/(present+absent) over settled school
 * days only (Fridays and holidays excluded; today before 20:00 with
 * no record is pending and counts as neither). Late means a scan
 * after 08:00 — see AttendanceStatus.LATE_CUTOFF_MINUTES.
 */
@Composable
fun AttendanceDashboardScreen(vm: GuardianViewModel, onBack: () -> Unit) {
    val selected by vm.selectedStudent.collectAsState()
    val records by vm.selectedAttendance.collectAsState()
    val holidays by vm.holidays.collectAsState()
    val institutionName by vm.institutionName.collectAsState()
    val linked = selected
    val ownerInstitutionName by remember(linked?.ownerUid) {
        vm.institutionNameFor(linked?.ownerUid.orEmpty())
    }.collectAsState(initial = "")
    val cardInstitutionName = ownerInstitutionName.ifBlank { institutionName }

    val nowCal = remember { Calendar.getInstance(AttendanceStatus.DHAKA_TZ) }
    var viewedYear by remember { mutableStateOf(nowCal.get(Calendar.YEAR)) }
    var viewedMonth by remember { mutableStateOf(nowCal.get(Calendar.MONTH)) }

    val todayString = AttendanceStatus.dateString()
    val nowHour = AttendanceStatus.nowHour()
    val holidayDates = remember(holidays) { holidays.map { it.date }.toSet() }
    val summary = remember(records, holidayDates, viewedYear, viewedMonth, todayString, nowHour) {
        AttendanceStatus.computeMonthlySummary(
            records, holidayDates, viewedYear, viewedMonth, todayString, nowHour
        )
    }
    val byDate = remember(records) { records.associateBy { it.date } }
    val todayRecord = byDate[todayString]
    val todayStatus = AttendanceStatus.statusFor(todayRecord, todayString, todayString, nowHour)
    val (todayStatusText, todayStatusColor) = statusTextAndColor(todayStatus)

    LazyColumn(Modifier.fillMaxSize().padding(16.dp)) {
        item {
            ScreenHeader("শিক্ষার্থীর হাজিরা", onBack)
            Text(
                AttendanceStatus.bengaliTodayString(),
                style = MaterialTheme.typography.bodyLarge
            )
            Spacer(Modifier.height(8.dp))
            if (linked == null) {
                EmptyStateText("কোনো ছাত্র সংযুক্ত নেই।")
                return@item
            }
            StudentHeaderCard(linked, cardInstitutionName)
            SectionSpacer()
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp)) {
                    Text(
                        "আজ: $todayStatusText",
                        color = todayStatusColor,
                        style = MaterialTheme.typography.bodyLarge
                    )
                    if (todayRecord != null && AttendanceStatus.isLate(todayRecord.scannedAt)) {
                        Text(
                            "আজ দেরি হয়েছে (সকাল ০৮:০০-এর পরে স্ক্যান)।",
                            color = AbsentRed,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
            SectionSpacer()
            // Monthly summary.
            Text(
                "${AttendanceStatus.bengaliMonthYear(viewedYear, viewedMonth)}-এর সারাংশ",
                style = MaterialTheme.typography.titleMedium
            )
            Spacer(Modifier.height(8.dp))
            Card(Modifier.fillMaxWidth()) {
                Column(
                    Modifier.fillMaxWidth().padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        "${AttendanceStatus.toBengaliDigits(summary.percentage.toString())}%",
                        style = MaterialTheme.typography.headlineMedium,
                        color = GuardianGreen
                    )
                    Text("উপস্থিতির হার", style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(12.dp))
                    Row(Modifier.fillMaxWidth()) {
                        SummaryStat(
                            "উপস্থিত",
                            summary.present,
                            PresentGreen,
                            Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(8.dp))
                        SummaryStat(
                            "অনুপস্থিত",
                            summary.absent,
                            AbsentRed,
                            Modifier.weight(1f)
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(Modifier.fillMaxWidth()) {
                        SummaryStat(
                            "ছুটির দিন",
                            summary.holidayDays,
                            Grey700,
                            Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(8.dp))
                        SummaryStat("দেরি", summary.late, AbsentRed, Modifier.weight(1f))
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                "হার = উপস্থিত × ১০০ ÷ (উপস্থিত + অনুপস্থিত)। শুক্রবার ও ছুটির দিন " +
                    "হিসাবে ধরা হয় না। দেরি: সকাল ০৮:০০-এর পরে স্ক্যান।",
                style = MaterialTheme.typography.bodySmall,
                color = Grey700
            )
            SectionSpacer()
            // Month navigation.
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = {
                        if (viewedMonth == Calendar.JANUARY) {
                            viewedMonth = Calendar.DECEMBER
                            viewedYear -= 1
                        } else {
                            viewedMonth -= 1
                        }
                    },
                    modifier = Modifier.weight(1f)
                ) { Text("← আগের মাস") }
                Spacer(Modifier.width(8.dp))
                Text(
                    AttendanceStatus.bengaliMonthYear(viewedYear, viewedMonth),
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                OutlinedButton(
                    onClick = {
                        if (viewedMonth == Calendar.DECEMBER) {
                            viewedMonth = Calendar.JANUARY
                            viewedYear += 1
                        } else {
                            viewedMonth += 1
                        }
                    },
                    modifier = Modifier.weight(1f)
                ) { Text("পরের মাস →") }
            }
            Spacer(Modifier.height(12.dp))
        }
        item {
            // Weekday header: Saturday-first, the app's existing
            // convention (AttendanceStatus.DAY_NAMES), in short form.
            val shortNames = listOf("শনি", "রবি", "সোম", "মঙ্গল", "বুধ", "বৃহঃ", "শুক্র")
            Row(Modifier.fillMaxWidth()) {
                shortNames.forEach { name ->
                    Text(
                        name,
                        style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            val daysInMonth = AttendanceStatus.daysInMonth(viewedYear, viewedMonth)
            val offset = AttendanceStatus.firstDayOffset(viewedYear, viewedMonth)
            val cells: List<Int?> =
                List(offset) { null } + (1..daysInMonth).map { it }
            cells.chunked(7).forEach { week ->
                Row(Modifier.fillMaxWidth()) {
                    week.forEach { day ->
                        if (day == null) {
                            Spacer(Modifier.weight(1f).aspectRatio(1f))
                        } else {
                            val dateStr = "%04d-%02d-%02d".format(
                                java.util.Locale.US, viewedYear, viewedMonth + 1, day
                            )
                            val dayCal = Calendar.getInstance(AttendanceStatus.DHAKA_TZ).apply {
                                set(Calendar.YEAR, viewedYear)
                                set(Calendar.MONTH, viewedMonth)
                                set(Calendar.DAY_OF_MONTH, day)
                            }
                            val isFriday =
                                dayCal.get(Calendar.DAY_OF_WEEK) == Calendar.FRIDAY
                            val record = byDate[dateStr]
                            val mark = AttendanceStatus.markFor(
                                dateStr, record, dateStr in holidayDates,
                                isFriday, todayString, nowHour
                            )
                            val isLateDay =
                                record != null && AttendanceStatus.isLate(record.scannedAt)
                            val (markText, markColor) = when (mark) {
                                AttendanceStatus.DayMark.PRESENT -> "✓" to PresentGreen
                                AttendanceStatus.DayMark.ABSENT -> "✗" to AbsentRed
                                AttendanceStatus.DayMark.HOLIDAY -> "○" to Grey700
                                else -> "" to Grey700
                            }
                            Box(
                                Modifier.weight(1f).aspectRatio(1f),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(
                                        AttendanceStatus.toBengaliDigits(day.toString()),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = if (mark == AttendanceStatus.DayMark.FUTURE) Grey700
                                        else MaterialTheme.colorScheme.onSurface
                                    )
                                    if (markText.isNotEmpty()) {
                                        Text(
                                            markText,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = markColor
                                        )
                                    }
                                    if (mark == AttendanceStatus.DayMark.PRESENT && isLateDay) {
                                        Text(
                                            "দেরি",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = AbsentRed
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                "✓ উপস্থিত   •   ✗ অনুপস্থিত   •   ○ ছুটি / শুক্রবার",
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(12.dp))
            FootnoteText()
        }
    }
}

@Composable
private fun SummaryStat(label: String, value: Int, color: Color, modifier: Modifier = Modifier) {
    Card(modifier = modifier) {
        Column(
            Modifier.fillMaxWidth().padding(vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                AttendanceStatus.toBengaliDigits(value.toString()),
                style = MaterialTheme.typography.titleLarge,
                color = color
            )
            Text(label, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

// ------------------------------------------------------------ exam routine

/**
 * Exam routine: the guardian picks বছর (year) and পরীক্ষা (exam
 * name) from the values that exist in the data; entries are listed
 * sorted by date, showing subject, date and time.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExamRoutineScreen(vm: GuardianViewModel, onBack: () -> Unit) {
    val routines by vm.examRoutines.collectAsState()
    val years = remember(routines) { routines.map { it.year }.distinct().sorted() }
    var selectedYear by remember { mutableStateOf<String?>(null) }
    val effectiveYear = selectedYear?.takeIf { it in years } ?: years.firstOrNull()
    val examsForYear = remember(routines, effectiveYear) {
        routines.filter { it.year == effectiveYear }.map { it.examName }.distinct().sorted()
    }
    var selectedExam by remember { mutableStateOf<String?>(null) }
    val effectiveExam = selectedExam?.takeIf { it in examsForYear } ?: examsForYear.firstOrNull()
    val entries = remember(routines, effectiveYear, effectiveExam) {
        routines.filter { it.year == effectiveYear && it.examName == effectiveExam }
            .sortedBy { it.date }
    }

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        ScreenHeader("পরীক্ষার রুটিন", onBack)
        if (routines.isEmpty()) {
            EmptyStateText("কোনো পরীক্ষার রুটিন নেই।")
            Text(
                "পরীক্ষার রুটিন মাদ্রাসা থেকে যোগ করা হয়।",
                style = MaterialTheme.typography.bodyMedium
            )
            return
        }
        Text("বছর", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(6.dp))
        Row(Modifier.horizontalScroll(rememberScrollState())) {
            years.forEach { year ->
                FilterChip(
                    selected = year == effectiveYear,
                    onClick = { selectedYear = year; selectedExam = null },
                    label = { Text(year) }
                )
                Spacer(Modifier.width(8.dp))
            }
        }
        Spacer(Modifier.height(12.dp))
        Text("পরীক্ষা", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(6.dp))
        Row(Modifier.horizontalScroll(rememberScrollState())) {
            examsForYear.forEach { exam ->
                FilterChip(
                    selected = exam == effectiveExam,
                    onClick = { selectedExam = exam },
                    label = { Text(exam) }
                )
                Spacer(Modifier.width(8.dp))
            }
        }
        Spacer(Modifier.height(12.dp))
        if (entries.isEmpty()) {
            EmptyStateText("এই পরীক্ষার কোনো রুটিন নেই।")
            return
        }
        LazyColumn {
            items(entries) { entry ->
                Card(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Column(Modifier.padding(14.dp)) {
                        Text(entry.subject, style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(4.dp))
                        val dayName = AttendanceStatus.dayNameFor(entry.date)
                        Text(
                            "${AttendanceStatus.bengaliDateString(entry.date)}" +
                                if (dayName.isNotBlank()) " • $dayName" else "",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        if (entry.time.isNotBlank()) {
                            Text(
                                "সময়: ${entry.time}",
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- notices

/** Madrasa notices, newest first: title + body + date. */
@Composable
fun MadrasaNoticesScreen(vm: GuardianViewModel, onBack: () -> Unit) {
    val notices by vm.notices.collectAsState()
    val dateFmt = remember { AttendanceStatus.dateFormat() }
    val timeFmt = remember { AttendanceStatus.timeFormat() }
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        ScreenHeader("নোটিশ", onBack)
        if (notices.isEmpty()) {
            EmptyStateText("কোনো নোটিশ নেই।")
            Text(
                "নোটিশ মাদ্রাসা থেকে যোগ করা হয়।",
                style = MaterialTheme.typography.bodyMedium
            )
            return
        }
        LazyColumn {
            items(notices) { notice ->
                Card(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Column(Modifier.padding(14.dp)) {
                        Text(
                            notice.title.ifBlank { "নোটিশ" },
                            style = MaterialTheme.typography.titleMedium
                        )
                        if (notice.body.isNotBlank()) {
                            Spacer(Modifier.height(4.dp))
                            Text(notice.body, style = MaterialTheme.typography.bodyMedium)
                        }
                        Spacer(Modifier.height(4.dp))
                        val createdAt = notice.createdAt
                        Text(
                            if (createdAt != null) {
                                "${dateFmt.format(createdAt)} • ${timeFmt.format(createdAt)}"
                            } else {
                                "তারিখ নেই"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = Grey700
                        )
                    }
                }
            }
        }
    }
}

// --------------------------------------------------------------- homework

/** Homework for the linked student's class only, newest first. */
@Composable
fun HomeworkScreen(vm: GuardianViewModel, onBack: () -> Unit) {
    val selected by vm.selectedStudent.collectAsState()
    val homework by vm.homeworkForSelected.collectAsState()
    val institutionName by vm.institutionName.collectAsState()
    val linked = selected
    val ownerInstitutionName by remember(linked?.ownerUid) {
        vm.institutionNameFor(linked?.ownerUid.orEmpty())
    }.collectAsState(initial = "")
    val cardInstitutionName = ownerInstitutionName.ifBlank { institutionName }
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        ScreenHeader("হোমওয়ার্ক", onBack)
        if (linked == null) {
            EmptyStateText("কোনো ছাত্র সংযুক্ত নেই।")
            return
        }
        StudentHeaderCard(linked, cardInstitutionName)
        SectionSpacer()
        if (homework.isEmpty()) {
            EmptyStateText("এই শ্রেণির কোনো হোমওয়ার্ক নেই।")
            Text(
                "হোমওয়ার্ক মাদ্রাসা থেকে যোগ করা হয়।",
                style = MaterialTheme.typography.bodyMedium
            )
            return
        }
        LazyColumn {
            items(homework) { item ->
                Card(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Column(Modifier.padding(14.dp)) {
                        Text(item.subject, style = MaterialTheme.typography.titleMedium)
                        if (item.details.isNotBlank()) {
                            Spacer(Modifier.height(4.dp))
                            Text(item.details, style = MaterialTheme.typography.bodyMedium)
                        }
                        Spacer(Modifier.height(4.dp))
                        val dayName = AttendanceStatus.dayNameFor(item.date)
                        Text(
                            "${AttendanceStatus.bengaliDateString(item.date)}" +
                                if (dayName.isNotBlank()) " • $dayName" else "",
                            style = MaterialTheme.typography.bodySmall,
                            color = Grey700
                        )
                    }
                }
            }
        }
    }
}

// ----------------------------------------------------------- class routine

/**
 * Class routine for the linked student's class only, grouped by day
 * in Saturday-to-Friday order, entries within a day sorted by time.
 */
@Composable
fun ClassRoutineScreen(vm: GuardianViewModel, onBack: () -> Unit) {
    val selected by vm.selectedStudent.collectAsState()
    val routines by vm.classRoutinesForSelected.collectAsState()
    val institutionName by vm.institutionName.collectAsState()
    val linked = selected
    val ownerInstitutionName by remember(linked?.ownerUid) {
        vm.institutionNameFor(linked?.ownerUid.orEmpty())
    }.collectAsState(initial = "")
    val cardInstitutionName = ownerInstitutionName.ifBlank { institutionName }
    val grouped = remember(routines) {
        val byDay = routines.groupBy { it.dayOfWeek }
        AttendanceStatus.DAY_NAMES.mapNotNull { day ->
            byDay[day]?.let { day to it }
        } + byDay.filterKeys { it !in AttendanceStatus.DAY_NAMES }
            .entries.map { it.key to it.value }
    }
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        ScreenHeader("ক্লাস রুটিন", onBack)
        if (linked == null) {
            EmptyStateText("কোনো ছাত্র সংযুক্ত নেই।")
            return
        }
        StudentHeaderCard(linked, cardInstitutionName)
        SectionSpacer()
        if (routines.isEmpty()) {
            EmptyStateText("এই শ্রেণির কোনো ক্লাস রুটিন নেই।")
            Text(
                "ক্লাস রুটিন মাদ্রাসা থেকে যোগ করা হয়।",
                style = MaterialTheme.typography.bodyMedium
            )
            return
        }
        LazyColumn {
            grouped.forEach { (day, entries) ->
                item {
                    Text(day, style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(6.dp))
                }
                items(entries) { entry ->
                    Card(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                        Row(
                            Modifier.fillMaxWidth().padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                entry.subject,
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.weight(1f)
                            )
                            if (entry.time.isNotBlank()) {
                                Text(
                                    entry.time,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                        }
                    }
                }
                item { Spacer(Modifier.height(12.dp)) }
            }
        }
    }
}

// ------------------------------------------------------------------- fees

/** Bengali month label for a "yyyy-MM" monthKey, e.g. "ডিসেম্বর ২০২৬"; falls back to the raw key. */
private fun bengaliMonthKeyLabel(monthKey: String): String {
    val parts = monthKey.split("-")
    if (parts.size != 2) return monthKey
    val year = parts[0].toIntOrNull() ?: return monthKey
    val month = parts[1].toIntOrNull() ?: return monthKey
    if (month !in 1..12) return monthKey
    return "${AttendanceStatus.BENGALI_MONTHS[month - 1]} ${AttendanceStatus.toBengaliDigits(year.toString())}"
}

private fun feeKindLabel(kind: String): String = when (kind) {
    "monthly" -> "মাসিক বেতন"
    "exam" -> "পরীক্ষা ফি"
    else -> kind.ifBlank { "ফি" }
}

/** Taka amount without a trailing ".0": 500.0 -> "৫০০", 250.5 -> "২৫০.৫". */
private fun formatTaka(amount: Double): String {
    val text = if (amount == amount.toLong().toDouble()) {
        amount.toLong().toString()
    } else {
        amount.toString().trimEnd('0').trimEnd('.')
    }
    return AttendanceStatus.toBengaliDigits(text)
}

/**
 * Fees for the linked student only, read-only: total due (মোট বকেয়া)
 * at the top, then one card per record with month, kind, amount and
 * status (পরিশোধ with paid date, or বকেয়া). No toggles, no editing,
 * no writes — the scanner app (admin) writes the fees collection.
 */
@Composable
fun FeesScreen(vm: GuardianViewModel, onBack: () -> Unit) {
    val selected by vm.selectedStudent.collectAsState()
    val fees by vm.selectedFees.collectAsState()
    val institutionName by vm.institutionName.collectAsState()
    val linked = selected
    val ownerInstitutionName by remember(linked?.ownerUid) {
        vm.institutionNameFor(linked?.ownerUid.orEmpty())
    }.collectAsState(initial = "")
    val cardInstitutionName = ownerInstitutionName.ifBlank { institutionName }
    val dateFmt = remember { AttendanceStatus.dateFormat() }
    val totalDue = fees.filter { !it.paid }.sumOf { it.amount }
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        ScreenHeader("বেতন ও ফি", onBack)
        if (linked == null) {
            EmptyStateText("কোনো ছাত্র সংযুক্ত নেই।")
            return
        }
        StudentHeaderCard(linked, cardInstitutionName)
        SectionSpacer()
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp)) {
                Text("মোট বকেয়া", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                Text(
                    "${formatTaka(totalDue)} টাকা",
                    style = MaterialTheme.typography.headlineMedium,
                    color = if (totalDue > 0) AbsentRed else PresentGreen
                )
            }
        }
        SectionSpacer()
        if (fees.isEmpty()) {
            EmptyStateText("কোনো বেতন / ফি-র তথ্য নেই।")
            Text(
                "বেতন ও ফি-র তথ্য মাদ্রাসা থেকে যোগ করা হয়।",
                style = MaterialTheme.typography.bodyMedium
            )
            return
        }
        LazyColumn {
            items(fees) { fee ->
                Card(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Column(Modifier.padding(14.dp)) {
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                bengaliMonthKeyLabel(fee.monthKey),
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                if (fee.paid) "পরিশোধ" else "বকেয়া",
                                style = MaterialTheme.typography.titleMedium,
                                color = if (fee.paid) PresentGreen else AbsentRed
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "${feeKindLabel(fee.kind)} • ${formatTaka(fee.amount)} টাকা",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        if (fee.paid) {
                            val paidAt = fee.paidAt
                            if (paidAt != null) {
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    "পরিশোধের তারিখ: ${dateFmt.format(paidAt)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Grey700
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

// -------------------------------------------------------------- dismissal

/**
 * Dismissal ("ছুটির হাজিরা") history for the linked student only,
 * read-only: newest first, one card per day with the Bengali date
 * and the dismissal (scan) time in Dhaka time. The list is live —
 * the snapshot-listener flow updates it the moment a dismissal
 * scan is recorded, with no manual refresh. Written only by the
 * scanner app's "ছুটির হাজিরা স্ক্যান" mode, in a separate
 * collection from morning attendance.
 */
@Composable
fun DismissalScreen(vm: GuardianViewModel, onBack: () -> Unit) {
    val selected by vm.selectedStudent.collectAsState()
    val dismissals by vm.selectedDismissals.collectAsState()
    val institutionName by vm.institutionName.collectAsState()
    val linked = selected
    val ownerInstitutionName by remember(linked?.ownerUid) {
        vm.institutionNameFor(linked?.ownerUid.orEmpty())
    }.collectAsState(initial = "")
    val cardInstitutionName = ownerInstitutionName.ifBlank { institutionName }
    val timeFmt = remember { AttendanceStatus.timeFormat() }
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        ScreenHeader("ছুটির হাজিরা", onBack)
        if (linked == null) {
            EmptyStateText("কোনো ছাত্র সংযুক্ত নেই।")
            return
        }
        StudentHeaderCard(linked, cardInstitutionName)
        SectionSpacer()
        if (dismissals.isEmpty()) {
            EmptyStateText("কোনো ছুটির হাজিরা নেই।")
            Text(
                "ছুটির সময় স্ক্যান হলে এখানে সময়সহ দেখাবে।",
                style = MaterialTheme.typography.bodyMedium
            )
            return
        }
        LazyColumn {
            items(dismissals) { record ->
                Card(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Column(Modifier.padding(14.dp)) {
                        val dayName = AttendanceStatus.dayNameFor(record.date)
                        Text(
                            AttendanceStatus.bengaliDateString(record.date) +
                                if (dayName.isNotBlank()) " • $dayName" else "",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "ছুটির সময়: ${timeFmt.format(Date(record.scannedAt))}",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
        }
    }
}

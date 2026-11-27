package com.institution.idscanner.guardian.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.institution.idscanner.guardian.data.AttendanceStatus
import java.util.Date

/**
 * Read-only guardian screens. No add/edit/delete, no scan, no admin —
 * every screen only displays Firestore data for the linked student(s).
 */

/** Today's attendance for the selected student, with the shared status rules. */
@Composable
fun TodayScreen(vm: GuardianViewModel) {
    val selected by vm.selectedStudent.collectAsState()
    val records by vm.selectedAttendance.collectAsState()
    val institutionName by vm.institutionName.collectAsState()
    val linked = selected
    // The selected student's own owner's institution name, falling
    // back to the first non-blank owner name.
    val ownerInstitutionName by remember(linked?.ownerUid) {
        vm.institutionNameFor(linked?.ownerUid.orEmpty())
    }.collectAsState(initial = "")
    val cardInstitutionName = ownerInstitutionName.ifBlank { institutionName }
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Text("আজকের হাজিরা", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(8.dp))
        if (linked == null) {
            EmptyStateText("কোনো ছাত্র সংযুক্ত নেই।")
            return
        }
        StudentHeaderCard(linked, cardInstitutionName)
        SectionSpacer()
        val todayString = AttendanceStatus.dateString()
        val nowHour = AttendanceStatus.nowHour()
        val record = records.firstOrNull { it.date == todayString }
        val today = AttendanceStatus.weekDays(0).firstOrNull { it.dateString == todayString }
        val dayName = today?.dayName.orEmpty()
        val dateFmt = remember { AttendanceStatus.dateFormat() }
        val status = AttendanceStatus.statusFor(record, todayString, todayString, nowHour)
        val (statusText, statusColor) = statusTextAndColor(status)
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp)) {
                Text(
                    "আজ • $dayName • ${dateFmt.format(Date())}",
                    style = MaterialTheme.typography.titleMedium
                )
                Spacer(Modifier.height(6.dp))
                Text(statusText, color = statusColor, style = MaterialTheme.typography.bodyLarge)
            }
        }
        SectionSpacer()
        FootnoteText()
    }
}

/** Weekly Saturday–Friday attendance, same rules and footnote as the scanner app. */
@Composable
fun WeeklyScreen(vm: GuardianViewModel) {
    val selected by vm.selectedStudent.collectAsState()
    val records by vm.selectedAttendance.collectAsState()
    val institutionName by vm.institutionName.collectAsState()
    val linked = selected
    val ownerInstitutionName by remember(linked?.ownerUid) {
        vm.institutionNameFor(linked?.ownerUid.orEmpty())
    }.collectAsState(initial = "")
    val cardInstitutionName = ownerInstitutionName.ifBlank { institutionName }
    var weekOffset by remember { mutableStateOf(0) }

    val todayString = AttendanceStatus.dateString()
    val nowHour = AttendanceStatus.nowHour()
    val weekDays = remember(weekOffset) { AttendanceStatus.weekDays(weekOffset) }
    val byDate = remember(records) { records.associateBy { it.date } }
    val dateFmt = remember { AttendanceStatus.dateFormat() }
    val weekLabel = if (weekDays.isNotEmpty()) {
        "${dateFmt.format(Date(weekDays.first().dateMillis))} — ${dateFmt.format(Date(weekDays.last().dateMillis))}"
    } else ""

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Text("সাপ্তাহিক হাজিরা", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(8.dp))
        if (linked == null) {
            EmptyStateText("কোনো ছাত্র সংযুক্ত নেই।")
            return
        }
        StudentHeaderCard(linked, cardInstitutionName)
        SectionSpacer()
        Row(Modifier.fillMaxWidth()) {
            OutlinedButton(
                onClick = { weekOffset -= 1 },
                modifier = Modifier.weight(1f)
            ) { Text("← আগের সপ্তাহ") }
            Spacer(Modifier.width(8.dp))
            OutlinedButton(
                onClick = { weekOffset += 1 },
                modifier = Modifier.weight(1f)
            ) { Text("পরের সপ্তাহ →") }
        }
        Spacer(Modifier.height(8.dp))
        Text(weekLabel, style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(8.dp))
        LazyColumn {
            items(weekDays) { day ->
                WeekDayRow(day, byDate[day.dateString], todayString, nowHour)
            }
        }
        Spacer(Modifier.height(12.dp))
        FootnoteText()
    }
}

/** Holidays list (users/{uid}/holidays, date order). Empty until the scanner app writes holidays. */
@Composable
fun HolidaysScreen(vm: GuardianViewModel) {
    val holidays by vm.holidays.collectAsState()
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Text("ছুটির তালিকা", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(8.dp))
        if (holidays.isEmpty()) {
            EmptyStateText("কোনো ছুটির তথ্য নেই।")
            Text(
                "ছুটির তথ্য মাদ্রাসা থেকে যোগ করা হয়।",
                style = MaterialTheme.typography.bodyMedium
            )
            return
        }
        LazyColumn {
            items(holidays) { holiday ->
                Card(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Column(Modifier.padding(14.dp)) {
                        Text(
                            holiday.title.ifBlank { "ছুটি" },
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            formatHolidayDate(holiday.date),
                            style = MaterialTheme.typography.bodyMedium
                        )
                        if (holiday.description.isNotBlank()) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                holiday.description,
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Notification history, newest first — written by the Cloud Function (see functions/index.js). */
@Composable
fun NotificationsScreen(vm: GuardianViewModel) {
    val notifications by vm.notifications.collectAsState()
    val students by vm.students.collectAsState()
    val timeFmt = remember { AttendanceStatus.timeFormat() }
    val dateFmt = remember { AttendanceStatus.dateFormat() }
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Text("নোটিফিকেশন", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(8.dp))
        if (notifications.isEmpty()) {
            EmptyStateText("এখনো কোনো নোটিফিকেশন আসেনি।")
            Text(
                "সন্তান হাজির হলে এখানে নোটিফিকেশন দেখাবে। ফোনে সরাসরি নোটিফিকেশন পেতে Cloud Function চালু থাকতে হবে (README-GUARDIAN.md দেখুন)।",
                style = MaterialTheme.typography.bodyMedium
            )
            return
        }
        LazyColumn {
            items(notifications) { item ->
                val studentName = students.firstOrNull {
                    it.student.studentId == item.studentId
                }?.student?.name.orEmpty()
                Card(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Column(Modifier.padding(14.dp)) {
                        Text(item.title, style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(4.dp))
                        Text(item.body, style = MaterialTheme.typography.bodyMedium)
                        Spacer(Modifier.height(4.dp))
                        val sentAt = item.sentAt?.toDate()
                        if (sentAt != null) {
                            Text(
                                "${dateFmt.format(sentAt)} • ${timeFmt.format(sentAt)}" +
                                    if (studentName.isNotBlank()) " • $studentName" else "",
                                style = MaterialTheme.typography.bodySmall
                            )
                        } else if (studentName.isNotBlank()) {
                            Text(studentName, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
    }
}

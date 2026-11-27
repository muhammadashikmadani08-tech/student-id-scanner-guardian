package com.institution.idscanner.guardian.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.institution.idscanner.guardian.data.AttendanceRecord
import com.institution.idscanner.guardian.data.AttendanceStatus
import com.institution.idscanner.guardian.data.LinkedStudent
import com.institution.idscanner.guardian.ui.theme.AbsentRed
import com.institution.idscanner.guardian.ui.theme.Grey700
import com.institution.idscanner.guardian.ui.theme.PresentGreen
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Shared read-only attendance views. The status logic lives in
 * [AttendanceStatus] so the today view and the weekly view can never
 * drift apart — and so they stay identical to the scanner app.
 */

/** Status label + colour, exactly as in the scanner app's weekly view. */
@Composable
fun statusTextAndColor(status: AttendanceStatus.Status): Pair<String, androidx.compose.ui.graphics.Color> {
    val timeFmt = remember { AttendanceStatus.timeFormat() }
    return when (status) {
        is AttendanceStatus.Status.Present -> {
            val session = AttendanceStatus.sessionLabel(status.scannedAt)
            "উপস্থিত • ${timeFmt.format(Date(status.scannedAt))} ($session)" to PresentGreen
        }
        AttendanceStatus.Status.Absent -> "অনুপস্থিত" to AbsentRed
        AttendanceStatus.Status.Pending -> "এখনো বাকি" to Grey700
    }
}

@Composable
fun StudentHeaderCard(linked: LinkedStudent, institutionName: String) {
    val student = linked.student
    Card(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            // Initial-letter avatar: photoUrl is never loaded (see Models.kt).
            Surface(
                modifier = Modifier.size(56.dp).clip(CircleShape),
                color = MaterialTheme.colorScheme.primaryContainer
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        student.name.firstOrNull()?.toString() ?: "?",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
            Spacer(Modifier.width(14.dp))
            Column {
                Text(student.name, style = MaterialTheme.typography.titleMedium)
                Text("আইডি: ${student.studentId}", style = MaterialTheme.typography.bodyMedium)
                if (student.className.isNotBlank()) {
                    Text(
                        "শ্রেণি: ${student.className}  •  রোল: ${student.roll}",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
                if (institutionName.isNotBlank()) {
                    Text(institutionName, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        if (student.fatherName.isNotBlank() || student.motherName.isNotBlank()) {
            Column(Modifier.padding(horizontal = 14.dp).padding(bottom = 12.dp)) {
                if (student.fatherName.isNotBlank()) {
                    Text("পিতা: ${student.fatherName}", style = MaterialTheme.typography.bodyMedium)
                }
                if (student.motherName.isNotBlank()) {
                    Text("মাতা: ${student.motherName}", style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

@Composable
fun WeekDayRow(
    day: AttendanceStatus.WeekDay,
    record: AttendanceRecord?,
    todayString: String,
    nowHour: Int
) {
    val status = AttendanceStatus.statusFor(record, day.dateString, todayString, nowHour)
    val (statusText, statusColor) = statusTextAndColor(status)
    val dateFmt = remember { AttendanceStatus.dateFormat() }
    Card(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Row(Modifier.fillMaxWidth().padding(14.dp)) {
            Column(Modifier.weight(1f)) {
                Text(day.dayName, style = MaterialTheme.typography.titleMedium)
                Text(
                    dateFmt.format(Date(day.dateMillis)),
                    style = MaterialTheme.typography.bodyMedium
                )
            }
            Text(statusText, color = statusColor, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
fun FootnoteText() {
    Text(
        AttendanceStatus.FOOTNOTE,
        style = MaterialTheme.typography.bodyMedium
    )
}

/** Parses a "yyyy-MM-dd" (Asia/Dhaka) date string for display. */
fun formatHolidayDate(dateString: String): String {
    return try {
        val parser = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
            timeZone = AttendanceStatus.DHAKA_TZ
        }
        val date = parser.parse(dateString) ?: return dateString
        AttendanceStatus.dateFormat().format(date)
    } catch (_: Exception) {
        dateString
    }
}

@Composable
fun EmptyStateText(text: String) {
    Box(Modifier.fillMaxWidth().padding(vertical = 32.dp), contentAlignment = Alignment.Center) {
        Text(text, style = MaterialTheme.typography.bodyMedium, color = Grey700)
    }
}

@Composable
fun SectionSpacer() {
    Spacer(Modifier.height(12.dp))
}

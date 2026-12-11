package com.institution.idscanner.guardian.widget

import android.content.Context
import android.graphics.Color
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.institution.idscanner.guardian.data.AttendanceRecord
import com.institution.idscanner.guardian.data.AttendanceStatus
import com.institution.idscanner.guardian.data.DismissalRecord
import com.institution.idscanner.guardian.data.GuardianRepository
import com.institution.idscanner.guardian.data.Student
import kotlinx.coroutines.tasks.await
import java.util.Locale

/**
 * Periodic background refresh for the home-screen widget (every 15
 * minutes, network required). Reads the SAME Firestore paths and the
 * SAME authorization as the app itself — see [GuardianRepository]:
 * the signed-in email (from the Auth token, never typed input) is
 * resolved against guardianLinks via a collectionGroup query, then
 * only that owner's linked students, attendance, dismissal and fees
 * are read. The app is read-only and so is this worker: it never
 * writes to Firestore.
 *
 * Multi-student choice: all linked students across every resolved
 * owner are merged and sorted by name, and the FIRST one is shown —
 * exactly the fallback the app's selected-student flow uses when no
 * student is picked. The student's name is always shown on the
 * widget, so it is obvious whose data it is.
 *
 * Failure handling: a signed-out user or a guardian with no link
 * stores a plain message (stale data from a previous sign-in is
 * never left on screen). A transient failure (network, rules/index
 * hiccup) leaves the last good state untouched and asks WorkManager
 * to retry with backoff.
 */
class WidgetRefreshWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        // Everything, including the Auth lookup, stays inside the
        // try: an uninitialised FirebaseApp must retry like any
        // other transient failure, never crash the worker.
        return try {
            val user = FirebaseAuth.getInstance().currentUser
            if (user == null) {
                storeMessage("অ্যাপে সাইন ইন করুন")
                return Result.success()
            }
            val email = user.email?.trim()?.lowercase(Locale.ROOT).orEmpty()
            if (email.isBlank()) {
                storeMessage("অ্যাপে সাইন ইন করুন")
                return Result.success()
            }

            when (val resolved = GuardianRepository.resolveLinks(email)) {
                is GuardianRepository.ResolveResult.NotRegistered -> {
                    storeMessage("কোনো শিক্ষার্থী যুক্ত নেই")
                    Result.success()
                }
                is GuardianRepository.ResolveResult.Error -> {
                    // Transient: keep the last good state, retry later.
                    Result.retry()
                }
                is GuardianRepository.ResolveResult.Authorized -> {
                    refreshFor(resolved.links)
                    Result.success()
                }
            }
        } catch (_: Exception) {
            Result.retry()
        }
    }

    private suspend fun refreshFor(links: List<com.institution.idscanner.guardian.data.ResolvedLink>) {
        val db = FirebaseFirestore.getInstance()
        val linked = links.flatMap { link ->
            readStudents(db, link.ownerUid, link.link.studentIds)
                .map { student ->
                    com.institution.idscanner.guardian.data.LinkedStudent(link.ownerUid, student)
                }
        }.sortedBy { it.student.name }
        val first = linked.firstOrNull()
        if (first == null) {
            storeMessage("কোনো শিক্ষার্থী যুক্ত নেই")
            return
        }

        val today = AttendanceStatus.dateString()
        val nowHour = AttendanceStatus.nowHour()

        val attendance = readTodayAttendance(db, first.ownerUid, first.student.studentId, today)
        val dismissal = readTodayDismissal(db, first.ownerUid, first.student.studentId, today)
        val fees = readFees(db, first.ownerUid, first.student.studentId)

        val attendanceText: String
        val attendanceColor: Int
        when {
            attendance != null -> {
                attendanceText = "উপস্থিত • ${formatScanTime(attendance.scannedAt)}"
                attendanceColor = Color.parseColor("#2E7D32")
            }
            nowHour >= AttendanceStatus.ABSENT_HOUR -> {
                attendanceText = "অনুপস্থিত"
                attendanceColor = Color.parseColor("#C62828")
            }
            else -> {
                attendanceText = "এখনো বাকি"
                attendanceColor = Color.parseColor("#616161")
            }
        }

        val dismissalText: String
        val dismissalColor: Int
        if (dismissal != null) {
            dismissalText = "ছুটি হয়েছে • ${formatScanTime(dismissal.scannedAt)}"
            dismissalColor = Color.parseColor("#2E7D32")
        } else {
            dismissalText = "ছুটি হয়নি"
            dismissalColor = Color.parseColor("#616161")
        }

        // Fee line mirrors the fees screen's "মোট বকেয়া": the sum of
        // every unpaid fee record for this student. Paid-up (or no
        // records at all) shows "পরিশোধিত" only when records exist;
        // with no records the row is hidden, never guessed.
        val unpaidTotal = fees.filter { !it.paid }.sumOf { it.amount }
        val feeText: String?
        val feeColor: Int
        when {
            unpaidTotal > 0 -> {
                feeText = "বকেয়া ${formatTaka(unpaidTotal)} টাকা"
                feeColor = Color.parseColor("#C62828")
            }
            fees.isNotEmpty() -> {
                feeText = "পরিশোধিত"
                feeColor = Color.parseColor("#2E7D32")
            }
            else -> {
                feeText = null
                feeColor = Color.DKGRAY
            }
        }

        val state = WidgetState(
            studentName = first.student.name,
            studentClass = first.student.className,
            attendanceText = attendanceText,
            attendanceColor = attendanceColor,
            dismissalText = dismissalText,
            dismissalColor = dismissalColor,
            feeText = feeText,
            feeColor = feeColor,
            updatedText = formatUpdatedStamp()
        )
        WidgetStore.save(applicationContext, state)
        GuardianWidgetProvider.updateAllWidgets(applicationContext)
    }

    private fun storeMessage(message: String) {
        WidgetStore.save(applicationContext, WidgetState(message = message))
        GuardianWidgetProvider.updateAllWidgets(applicationContext)
    }

    private suspend fun readStudents(
        db: FirebaseFirestore,
        ownerUid: String,
        studentIds: List<String>
    ): List<Student> {
        val students = db.collection("users").document(ownerUid).collection("students")
        return studentIds.distinct().mapNotNull { id ->
            runCatching { students.document(id).get().await() }.getOrNull()
                ?.takeIf { it.exists() }
                ?.toObject(Student::class.java)
                ?.also { if (it.studentId.isBlank()) it.studentId = id }
        }
    }

    private suspend fun readTodayAttendance(
        db: FirebaseFirestore,
        ownerUid: String,
        studentId: String,
        today: String
    ): AttendanceRecord? {
        val snap = runCatching {
            db.collection("users").document(ownerUid).collection("attendance")
                .whereEqualTo("studentId", studentId)
                .get().await()
        }.getOrNull() ?: return null
        return snap.documents.mapNotNull { doc ->
            doc.toObject(AttendanceRecord::class.java)?.also { it.id = doc.id }
        }.firstOrNull { it.date == today }
    }

    private suspend fun readTodayDismissal(
        db: FirebaseFirestore,
        ownerUid: String,
        studentId: String,
        today: String
    ): DismissalRecord? {
        val snap = runCatching {
            db.collection("users").document(ownerUid).collection("dismissal")
                .whereEqualTo("studentId", studentId)
                .get().await()
        }.getOrNull() ?: return null
        return snap.documents.mapNotNull { doc ->
            doc.toObject(DismissalRecord::class.java)?.also { it.id = doc.id }
        }.firstOrNull { it.date == today }
    }

    /**
     * Fee amounts are read defensively as [Number] and converted:
     * the scanner app writes `amount` as a Long while the app model
     * reads it as Double — raw parsing accepts either, so a mixed
     * history can never crash the widget.
     */
    private suspend fun readFees(
        db: FirebaseFirestore,
        ownerUid: String,
        studentId: String
    ): List<FeeEntry> {
        val snap = runCatching {
            db.collection("users").document(ownerUid).collection("fees")
                .whereEqualTo("studentId", studentId)
                .get().await()
        }.getOrNull() ?: return emptyList()
        return snap.documents.map { doc ->
            FeeEntry(
                amount = (doc.get("amount") as? Number)?.toDouble() ?: 0.0,
                paid = doc.getBoolean("paid") ?: false
            )
        }
    }

    private data class FeeEntry(val amount: Double, val paid: Boolean)
}

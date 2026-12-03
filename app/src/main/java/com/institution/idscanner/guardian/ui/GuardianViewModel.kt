package com.institution.idscanner.guardian.ui

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.messaging.FirebaseMessaging
import com.institution.idscanner.guardian.auth.EmailAuthManager
import com.institution.idscanner.guardian.data.AttendanceRecord
import com.institution.idscanner.guardian.data.AttendanceStatus
import com.institution.idscanner.guardian.data.ClassRoutine
import com.institution.idscanner.guardian.data.DismissalRecord
import com.institution.idscanner.guardian.data.ExamRoutine
import com.institution.idscanner.guardian.data.FeeRecord
import com.institution.idscanner.guardian.data.GuardianRepository
import com.institution.idscanner.guardian.data.Holiday
import com.institution.idscanner.guardian.data.HomeworkItem
import com.institution.idscanner.guardian.data.MadrasaNotice
import com.institution.idscanner.guardian.data.LinkedStudent
import com.institution.idscanner.guardian.data.NotificationItem
import com.institution.idscanner.guardian.data.ResolvedLink
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

/**
 * Read-only ViewModel for an authorized guardian. Created only after
 * [GuardianRepository.resolveLinks] found at least one guardian link
 * for the signed-in email. There are no add/edit/delete/scan/
 * admin operations anywhere in this ViewModel — every flow below is a
 * Firestore read, plus the single FCM-token registration write.
 *
 * Multiple links (same email, children under different owner UIDs)
 * are merged: students from every owner appear in one list, holidays
 * and notifications are merged across owners, and the institution
 * name shown is the first non-blank owner profile name; each
 * student card shows its own owner's name when owners differ.
 */
class GuardianViewModel(
    private val links: List<ResolvedLink>,
    private val auth: EmailAuthManager
) : ViewModel() {

    val verifiedEmail: String? get() = auth.signedInEmail

    private val repositories: Map<String, GuardianRepository> =
        links.map { it.ownerUid }.distinct()
            .associateWith { GuardianRepository(it) }

    private val studentIdsByOwner: Map<String, List<String>> =
        links.groupBy({ it.ownerUid }, { it.link.studentIds })
            .mapValues { (_, lists) -> lists.flatten().distinct() }

    val students: StateFlow<List<LinkedStudent>> =
        combine(
            repositories.map { (ownerUid, repo) ->
                repo.linkedStudents(studentIdsByOwner[ownerUid].orEmpty())
                    .map { students -> students.map { LinkedStudent(ownerUid, it) } }
            }
        ) { arrays ->
            arrays.flatMap { it }.sortedBy { it.student.name }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _selectedStudentId = MutableStateFlow<String?>(null)
    fun selectStudent(studentId: String) {
        _selectedStudentId.value = studentId
    }

    /** Selected student, falling back to the first linked student. */
    val selectedStudent: StateFlow<LinkedStudent?> =
        combine(students, _selectedStudentId) { list, id ->
            list.firstOrNull { it.student.studentId == id } ?: list.firstOrNull()
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    /** Attendance records for the selected student (all dates). */
    private val _selectedAttendance =
        MutableStateFlow<List<AttendanceRecord>>(emptyList())
    val selectedAttendance: StateFlow<List<AttendanceRecord>> =
        _selectedAttendance.asStateFlow()

    init {
        // Follows the selected student: each new selection cancels the
        // previous student's listener and subscribes to the new one.
        // (collectLatest, not flatMapLatest, to avoid experimental APIs
        // on the pinned coroutines version.)
        viewModelScope.launch {
            selectedStudent.collectLatest { linked ->
                if (linked == null) {
                    _selectedAttendance.value = emptyList()
                } else {
                    repositories[linked.ownerUid]
                        ?.attendanceFor(linked.student.studentId)
                        ?.collect { _selectedAttendance.value = it }
                        ?: run { _selectedAttendance.value = emptyList() }
                }
            }
        }
    }

    /** Fee records for the selected student (all months, newest first). */
    private val _selectedFees =
        MutableStateFlow<List<FeeRecord>>(emptyList())
    val selectedFees: StateFlow<List<FeeRecord>> =
        _selectedFees.asStateFlow()

    init {
        // Follows the selected student, same pattern as attendance
        // above: each new selection cancels the previous student's
        // listener and subscribes to the new one.
        viewModelScope.launch {
            selectedStudent.collectLatest { linked ->
                if (linked == null) {
                    _selectedFees.value = emptyList()
                } else {
                    repositories[linked.ownerUid]
                        ?.feesFor(linked.student.studentId)
                        ?.collect { _selectedFees.value = it }
                        ?: run { _selectedFees.value = emptyList() }
                }
            }
        }
    }

    /** Dismissal ("ছুটির হাজিরা") records for the selected student
     *  (newest first). Live: the snapshot listener updates this flow
     *  the moment a dismissal scan lands, so the home banner shows
     *  the dismissal time without a refresh. */
    private val _selectedDismissals =
        MutableStateFlow<List<DismissalRecord>>(emptyList())
    val selectedDismissals: StateFlow<List<DismissalRecord>> =
        _selectedDismissals.asStateFlow()

    init {
        // Follows the selected student, same pattern as fees above:
        // each new selection cancels the previous student's listener
        // and subscribes to the new one.
        viewModelScope.launch {
            selectedStudent.collectLatest { linked ->
                if (linked == null) {
                    _selectedDismissals.value = emptyList()
                } else {
                    repositories[linked.ownerUid]
                        ?.dismissalsFor(linked.student.studentId)
                        ?.collect { _selectedDismissals.value = it }
                        ?: run { _selectedDismissals.value = emptyList() }
                }
            }
        }
    }

    /** Institution name: first non-blank owner profile name. */
    val institutionName: StateFlow<String> =
        combine(repositories.values.map { it.institutionName }) { names ->
            names.firstOrNull { it.isNotBlank() }.orEmpty()
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "")

    /** Institution name per owner, for the student card when owners differ. */
    private val institutionNameByOwner: StateFlow<Map<String, String>> =
        combine(repositories.map { (ownerUid, repo) ->
            repo.institutionName.map { ownerUid to it }
        }) { pairs -> pairs.toMap() }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    fun institutionNameFor(ownerUid: String): Flow<String> =
        institutionNameByOwner.map { it[ownerUid].orEmpty() }

    /** Holidays merged across owners, in date order. */
    val holidays: StateFlow<List<Holiday>> =
        combine(repositories.values.map { it.holidays }) { arrays ->
            arrays.flatMap { it }.sortedBy { it.date }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** Exam routines merged across owners, sorted by date. */
    val examRoutines: StateFlow<List<ExamRoutine>> =
        combine(repositories.values.map { it.examRoutines }) { arrays ->
            arrays.flatMap { it }.sortedWith(compareBy({ it.date }, { it.time }))
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** Notices merged across owners, newest first. */
    val notices: StateFlow<List<MadrasaNotice>> =
        combine(repositories.values.map { it.notices }) { arrays ->
            arrays.flatMap { it }.sortedByDescending { it.createdAt?.time ?: 0L }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val allHomework: StateFlow<List<HomeworkItem>> =
        combine(repositories.values.map { it.homework }) { arrays ->
            arrays.flatMap { it }.sortedByDescending { it.date }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val allClassRoutines: StateFlow<List<ClassRoutine>> =
        combine(repositories.values.map { it.classRoutines }) { arrays ->
            arrays.flatMap { it }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /**
     * Homework for the SELECTED student's class only (exact className
     * match after trimming). Empty when no student is selected or the
     * student's class is blank.
     */
    val homeworkForSelected: StateFlow<List<HomeworkItem>> =
        combine(selectedStudent, allHomework) { linked, items ->
            val className = linked?.student?.className?.trim().orEmpty()
            if (className.isBlank()) emptyList()
            else items.filter { it.className.trim() == className }
                .sortedByDescending { it.date }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /**
     * Class routines for the SELECTED student's class only, sorted by
     * day (Saturday-to-Friday, AttendanceStatus.DAY_NAMES order) and
     * then by time string within the day.
     */
    val classRoutinesForSelected: StateFlow<List<ClassRoutine>> =
        combine(selectedStudent, allClassRoutines) { linked, items ->
            val className = linked?.student?.className?.trim().orEmpty()
            if (className.isBlank()) emptyList()
            else items.filter { it.className.trim() == className }
                .sortedWith(
                    compareBy(
                        { AttendanceStatus.DAY_NAMES.indexOf(it.dayOfWeek).let { i -> if (i < 0) 99 else i } },
                        { it.time }
                    )
                )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** Notification history merged across owners, newest first. */
    val notifications: StateFlow<List<NotificationItem>> =
        combine(repositories.values.map { it.notifications }) { arrays ->
            arrays.flatMap { it }.sortedByDescending { it.sentAt?.time ?: 0L }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    init {
        registerFcmToken()
    }

    /**
     * Gets this device's FCM token and stores it on EVERY resolved
     * guardian link with arrayUnion (merge — studentIds untouched).
     * Runs once per ViewModel creation (i.e. per authorized login).
     * A failure (e.g. no network) is logged, not shown: push simply
     * will not arrive until the next app start re-registers the token,
     * while in-app data keeps working.
     */
    private fun registerFcmToken() {
        viewModelScope.launch {
            try {
                val token = FirebaseMessaging.getInstance().token.await()
                links.forEach { link ->
                    runCatching {
                        repositories[link.ownerUid]
                            ?.registerFcmToken(link.linkId, token)
                    }
                }
            } catch (e: Exception) {
                Log.w("GuardianViewModel", "FCM token registration failed", e)
            }
        }
    }

    fun signOut() {
        viewModelScope.launch { auth.signOut() }
    }
}

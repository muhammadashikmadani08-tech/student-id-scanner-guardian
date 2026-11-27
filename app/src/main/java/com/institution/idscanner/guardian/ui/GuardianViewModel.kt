package com.institution.idscanner.guardian.ui

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.messaging.FirebaseMessaging
import com.institution.idscanner.guardian.auth.PhoneAuthManager
import com.institution.idscanner.guardian.data.AttendanceRecord
import com.institution.idscanner.guardian.data.GuardianRepository
import com.institution.idscanner.guardian.data.Holiday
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
 * for the verified phone number. There are no add/edit/delete/scan/
 * admin operations anywhere in this ViewModel — every flow below is a
 * Firestore read, plus the single FCM-token registration write.
 *
 * Multiple links (same number, children under different owner UIDs)
 * are merged: students from every owner appear in one list, holidays
 * and notifications are merged across owners, and the institution
 * name shown is the first non-blank owner profile name; each
 * student card shows its own owner's name when owners differ.
 */
class GuardianViewModel(
    private val links: List<ResolvedLink>,
    private val auth: PhoneAuthManager
) : ViewModel() {

    val verifiedPhone: String? get() = auth.verifiedPhoneNumber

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

    /** Notification history merged across owners, newest first. */
    val notifications: StateFlow<List<NotificationItem>> =
        combine(repositories.values.map { it.notifications }) { arrays ->
            arrays.flatMap { it }.sortedWith(
                compareByDescending<NotificationItem> {
                    it.sentAt?.seconds ?: 0L
                }.thenByDescending { it.sentAt?.nanoseconds ?: 0 }
            )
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

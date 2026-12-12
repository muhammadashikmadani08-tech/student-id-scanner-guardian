package com.institution.idscanner.guardian.data

import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

/**
 * Read-only Firestore access for ONE scanner-app owner (one madrasa
 * account, keyed by the owner's Firebase UID).
 *
 * AUTHORIZATION — read this before changing anything here:
 * The guardian's email comes from the Firebase Auth token
 * (FirebaseUser.email after email/password sign-in, lowercased and
 * trimmed), never from text the user typed. [resolveLinks] runs a
 * collectionGroup query on "guardianLinks" where email == that
 * verified email. Each matching document yields its ownerUid (from
 * the document path users/{ownerUid}/guardianLinks/{linkId}) and its
 * studentIds. This repository then reads ONLY that owner's
 * students/attendance/dismissal/holidays/notifications, and only the linked
 * studentIds.
 *
 * HONEST LIMITS (also in README-GUARDIAN.md and firestore-guardian.rules):
 *  - The collectionGroup query needs a collection-group index on
 *    guardianLinks.email (Firestore returns a create-index link on
 *    first failure) AND rules that allow it (see
 *    firestore-guardian.rules). Until both exist, resolution fails
 *    and the app shows an error instead of any data.
 *  - A guardian whose email is linked under several owner UIDs
 *    (children in different madrasas/accounts) gets ALL matching
 *    links; the UI merges them and the student selector spans owners.
 *  - No matching link means "not registered": the caller signs the
 *    user out and shows that message. Nothing is shown without a link.
 *  - Exam routines, notices, homework and class routines are read
 *    with collection listeners (no orderBy, sorted in memory, so no
 *    composite index is needed); the UI filters homework / class
 *    routines to the linked student's class. Fees are read with
 *    whereEqualTo("studentId", ...) for the linked id only, sorted
 *    in memory by monthKey (newest first). Until the scanner app
 *    writes these collections they stay empty — the reads still work
 *    (Firestore is schemaless) and show an empty state.
 *  - Students are read one document at a time (per-document listeners),
 *    not with a collection list, so a guardian can only ever observe
 *    the linked student documents. Attendance is queried with
 *    whereEqualTo("studentId", ...) for the linked id only, sorted in
 *    memory (no composite index needed — same in-memory pattern the
 *    cloud app uses for search).
 *  - The ONLY write this app ever makes is adding its FCM token to
 *    the guardian link document via arrayUnion (see [registerFcmToken]).
 *    It must never overwrite studentIds: SetOptions.merge() +
 *    arrayUnion only touches fcmTokens.
 */
class GuardianRepository(private val ownerUid: String) {

    /**
     * Result of resolving a verified email against guardianLinks.
     * Declared directly on the class (not inside the companion object)
     * so `GuardianRepository.ResolveResult` resolves for callers and
     * `when` over it is exhaustive.
     */
    sealed class ResolveResult {
        data class Authorized(val links: List<ResolvedLink>) : ResolveResult()
        object NotRegistered : ResolveResult()
        data class Error(val message: String) : ResolveResult()
    }

    private val db: FirebaseFirestore = FirebaseFirestore.getInstance()

    private fun userDoc() = db.collection("users").document(ownerUid)
    private fun studentsRef() = userDoc().collection("students")
    private fun attendanceRef() = userDoc().collection("attendance")
    private fun dismissalRef() = userDoc().collection("dismissal")
    private fun holidaysRef() = userDoc().collection("holidays")
    private fun notificationsRef() = userDoc().collection("notifications")
    private fun examRoutinesRef() = userDoc().collection("examRoutines")
    private fun noticesRef() = userDoc().collection("notices")
    private fun homeworkRef() = userDoc().collection("homework")
    private fun classRoutinesRef() = userDoc().collection("classRoutines")
    private fun feesRef() = userDoc().collection("fees")
    private fun profileRef() = userDoc().collection("settings").document("profile")

    /**
     * Live list of the linked students only. One snapshot listener per
     * student document; results are merged and sorted by name.
     */
    fun linkedStudents(studentIds: List<String>): Flow<List<Student>> = callbackFlow {
        if (studentIds.isEmpty()) {
            trySend(emptyList())
            awaitClose { }
            return@callbackFlow
        }
        val byId = mutableMapOf<String, Student>()
        val regs = studentIds.distinct().map { id ->
            studentsRef().document(id).addSnapshotListener { snap, _ ->
                if (snap != null && snap.exists()) {
                    val student = snap.toObject(Student::class.java)
                    if (student != null) {
                        if (student.studentId.isBlank()) student.studentId = snap.id
                        byId[id] = student
                    }
                } else {
                    byId.remove(id)
                }
                trySend(byId.values.sortedBy { it.name })
            }
        }
        awaitClose { regs.forEach { it.remove() } }
    }

    /** All attendance records for one linked student, oldest first. */
    fun attendanceFor(studentId: String): Flow<List<AttendanceRecord>> = callbackFlow {
        // No orderBy: whereEqualTo on one field needs no composite index;
        // sort in memory by date (records are few per student).
        val reg = attendanceRef().whereEqualTo("studentId", studentId)
            .addSnapshotListener { snap, _ ->
                val list = snap?.documents?.mapNotNull { doc ->
                    doc.toObject(AttendanceRecord::class.java)?.also { it.id = doc.id }
                }.orEmpty().sortedBy { it.date }
                trySend(list)
            }
        awaitClose { reg.remove() }
    }

    /** Dismissal ("ছুটির হাজিরা") records for one linked student,
     *  newest first. Same pattern as [feesFor]: whereEqualTo on one
     *  field (no composite index), sorted in memory. The snapshot
     *  listener keeps the home banner live while the app is open. */
    fun dismissalsFor(studentId: String): Flow<List<DismissalRecord>> = callbackFlow {
        val reg = dismissalRef().whereEqualTo("studentId", studentId)
            .addSnapshotListener { snap, _ ->
                val list = snap?.documents?.mapNotNull { doc ->
                    doc.toObject(DismissalRecord::class.java)?.also { it.id = doc.id }
                }.orEmpty().sortedWith(
                    compareByDescending<DismissalRecord> { it.date }
                        .thenByDescending { it.scannedAt }
                )
                trySend(list)
            }
        awaitClose { reg.remove() }
    }

    /** Holidays for this owner, in date order (single-field orderBy). */
    val holidays: Flow<List<Holiday>> = callbackFlow {
        val reg = holidaysRef().orderBy("date")
            .addSnapshotListener { snap, _ ->
                val list = snap?.documents?.mapNotNull { doc ->
                    doc.toObject(Holiday::class.java)?.also { it.id = doc.id }
                }.orEmpty()
                trySend(list)
            }
        awaitClose { reg.remove() }
    }

    /** Notification history, newest first (single-field orderBy). */
    val notifications: Flow<List<NotificationItem>> = callbackFlow {
        val reg = notificationsRef().orderBy("sentAt", Query.Direction.DESCENDING)
            .addSnapshotListener { snap, _ ->
                val list = snap?.documents?.mapNotNull { doc ->
                    doc.toObject(NotificationItem::class.java)?.also { it.id = doc.id }
                }.orEmpty()
                trySend(list)
            }
        awaitClose { reg.remove() }
    }

    /** Exam routines for this owner, sorted by date (in memory, no index needed). */
    val examRoutines: Flow<List<ExamRoutine>> = callbackFlow {
        val reg = examRoutinesRef()
            .addSnapshotListener { snap, _ ->
                val list = snap?.documents?.mapNotNull { doc ->
                    doc.toObject(ExamRoutine::class.java)?.also { it.id = doc.id }
                }.orEmpty().sortedWith(compareBy({ it.date }, { it.time }))
                trySend(list)
            }
        awaitClose { reg.remove() }
    }

    /** Notices for this owner, newest first (in memory, by createdAt). */
    val notices: Flow<List<MadrasaNotice>> = callbackFlow {
        val reg = noticesRef()
            .addSnapshotListener { snap, _ ->
                val list = snap?.documents?.mapNotNull { doc ->
                    doc.toObject(MadrasaNotice::class.java)?.also { it.id = doc.id }
                }.orEmpty().sortedByDescending { it.createdAt?.time ?: 0L }
                trySend(list)
            }
        awaitClose { reg.remove() }
    }

    /** Homework for this owner, newest first (in memory, by date). */
    val homework: Flow<List<HomeworkItem>> = callbackFlow {
        val reg = homeworkRef()
            .addSnapshotListener { snap, _ ->
                val list = snap?.documents?.mapNotNull { doc ->
                    doc.toObject(HomeworkItem::class.java)?.also { it.id = doc.id }
                }.orEmpty().sortedByDescending { it.date }
                trySend(list)
            }
        awaitClose { reg.remove() }
    }

    /** Class routines for this owner (grouping/sorting happens in the UI). */
    val classRoutines: Flow<List<ClassRoutine>> = callbackFlow {
        val reg = classRoutinesRef()
            .addSnapshotListener { snap, _ ->
                val list = snap?.documents?.mapNotNull { doc ->
                    doc.toObject(ClassRoutine::class.java)?.also { it.id = doc.id }
                }.orEmpty()
                trySend(list)
            }
        awaitClose { reg.remove() }
    }

    /** Fee records for one linked student, newest month first (in memory, no index needed). */
    fun feesFor(studentId: String): Flow<List<FeeRecord>> = callbackFlow {
        val reg = feesRef().whereEqualTo("studentId", studentId)
            .addSnapshotListener { snap, _ ->
                val list = snap?.documents?.mapNotNull { doc ->
                    doc.toObject(FeeRecord::class.java)?.also { it.id = doc.id }
                }.orEmpty().sortedWith(
                    compareByDescending<FeeRecord> { it.monthKey }
                        .thenBy { if (it.kind == "monthly") 0 else 1 }
                        .thenBy { it.kind }
                )
                trySend(list)
            }
        awaitClose { reg.remove() }
    }

    /** Institution name from the owner's profile document. */
    val institutionName: Flow<String> = callbackFlow {
        val reg = profileRef().addSnapshotListener { snap, _ ->
            val name = snap?.getString("institutionName").orEmpty()
            trySend(name)
        }
        awaitClose { reg.remove() }
    }

    /**
     * Stores this device's FCM token on the guardian link document.
     * arrayUnion + merge: appends the token without touching
     * studentIds, email, phone or any other field. Safe to call repeatedly
     * (arrayUnion de-duplicates) and safe if the token is unchanged.
     */
    suspend fun registerFcmToken(linkId: String, token: String) {
        if (token.isBlank()) return
        userDoc().collection("guardianLinks").document(linkId)
            .set(
                mapOf("fcmTokens" to FieldValue.arrayUnion(token)),
                SetOptions.merge()
            ).await()
    }

    companion object {

        /**
         * Finds every guardian link for the VERIFIED email.
         * [verifiedEmail] must be FirebaseUser.email (the value
         * from the Auth token, lowercased and trimmed), not typed
         * input. Uses a collectionGroup query so links under any
         * owner UID are found. Requires the guardianLinks
         * collection-group index on the `email` field and the
         * guardian rules (see firestore-guardian.rules); on an
         * index/rules failure Firestore throws and the caller shows
         * [ResolveResult.Error] with a Bengali message instead of
         * guessing.
         */
        suspend fun resolveLinks(verifiedEmail: String): ResolveResult {
            return try {
                val db = FirebaseFirestore.getInstance()
                val email = verifiedEmail.trim().lowercase()
                val snap = db.collectionGroup("guardianLinks")
                    .whereEqualTo("email", email)
                    .get()
                    .await()
                val links = snap.documents.mapNotNull { doc ->
                    // Owner UID comes from the path users/{uid}/guardianLinks/{linkId}.
                    val ownerUid = doc.reference.parent.parent?.id ?: return@mapNotNull null
                    val link = doc.toObject(GuardianLink::class.java) ?: return@mapNotNull null
                    ResolvedLink(ownerUid, doc.id, link)
                }
                    // Guardian-email verification (v1.8): exclude
                    // links pending verification (verified
                    // explicitly false). verified=true and a
                    // missing field (pre-v1.18 links, null) are
                    // both included. The Firestore query itself
                    // is unchanged — filtering happens here, so
                    // enforcement still depends on the Firestore
                    // rules update (see report: rules NOT changed
                    // in this working copy).
                    .filter { it.link.studentIds.isNotEmpty() && it.link.verified != false }
                if (links.isEmpty()) ResolveResult.NotRegistered
                else ResolveResult.Authorized(links)
            } catch (e: Exception) {
                ResolveResult.Error(
                    "রেজিস্টার তথ্য খুঁজতে সমস্যা হয়েছে। ইন্টারনেট দেখে আবার চেষ্টা করুন।"
                )
            }
        }
    }
}

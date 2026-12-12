package com.institution.idscanner.guardian.data

import com.google.firebase.firestore.Exclude
import com.google.firebase.firestore.ServerTimestamp
import java.util.Date

/**
 * Plain Firestore models. Every field has a default value so Firestore's
 * `toObject()` can always construct them. Field names in Firestore match
 * the property names below. This app is READ-ONLY: it never writes
 * students, attendance, dismissal, holidays, exam routines, notices, homework,
 * class routines or fees.
 *
 * Layout in Firestore (per scanner-app owner, keyed by Firebase UID):
 *   users/{uid}/students/{studentId}
 *   users/{uid}/attendance/{studentId_yyyy-MM-dd}
 *   users/{uid}/dismissal/{studentId_yyyy-MM-dd}
 *   users/{uid}/holidays/{autoId}
 *   users/{uid}/notifications/{autoId}
 *   users/{uid}/examRoutines/{autoId}
 *   users/{uid}/notices/{autoId}
 *   users/{uid}/homework/{autoId}
 *   users/{uid}/classRoutines/{autoId}
 *   users/{uid}/fees/{studentId_yyyy-MM_kind}
 *   users/{uid}/settings/profile
 *   users/{uid}/guardianLinks/{linkId}
 *
 * The guardianLinks / holidays / notifications collections do NOT exist
 * in the cloud scanner app yet (checked November 2026: the cloud app
 * writes only students, attendance, history and settings/profile).
 * Their field contracts are documented in README-GUARDIAN.md; until the
 * scanner app writes them, guardian resolution finds no link and the
 * holidays / notification lists stay empty. Do not silently change the
 * field names here without updating the scanner app and the README
 * together.
 */
data class Student(
    var studentId: String = "",
    var name: String = "",
    var fatherName: String = "",
    var motherName: String = "",
    var className: String = "",
    var roll: String = "",
    var session: String = "",
    var section: String = "",
    var phone: String = "",
    /**
     * Photo location in the cloud app: a Storage download URL, or an
     * absolute local file path on the SCANNER phone only (Storage is
     * not provisioned). Either way it cannot be loaded on the
     * guardian's phone, so the guardian UI deliberately does NOT try
     * to load it — it shows an initial-letter avatar instead.
     */
    var photoUrl: String = ""
)

/**
 * One attendance record per student per day. [date] is "yyyy-MM-dd" in
 * the Asia/Dhaka timezone. The document id is "$studentId_$date", so
 * repeat scans on the same day overwrite the same document.
 * Copied field-for-field from the cloud app's AttendanceRecord.
 */
data class AttendanceRecord(
    @get:Exclude
    var id: String = "",
    var studentId: String = "",
    var date: String = "",
    var scannedAt: Long = System.currentTimeMillis()
)

/**
 * One dismissal ("ছুটির হাজিরা") record per student per day, written
 * by the scanner app's dismissal scan mode into the SEPARATE
 * users/{uid}/dismissal collection — never morning attendance.
 * [date] is "yyyy-MM-dd" in the Asia/Dhaka timezone. The document
 * id is "$studentId_$date", so repeat scans on the same day
 * overwrite the same document (latest time wins).
 * Copied field-for-field from the cloud app's DismissalRecord.
 */
data class DismissalRecord(
    @get:Exclude
    var id: String = "",
    var studentId: String = "",
    var date: String = "",
    var scannedAt: Long = System.currentTimeMillis()
)

/**
 * A holiday entry written by the scanner app (madrasa) at
 * users/{uid}/holidays. Contract (see README-GUARDIAN.md):
 *   date:        "yyyy-MM-dd" in Asia/Dhaka
 *   title:       holiday name, e.g. "ঈদুল ফিতর"
 *   description: optional detail, may be empty
 * If [title] is blank the UI falls back to "ছুটি".
 */
data class Holiday(
    @get:Exclude
    var id: String = "",
    var date: String = "",
    var title: String = "",
    var description: String = ""
)

/**
 * A notification-history entry. Written by the Cloud Function in
 * functions/index.js when an attendance record is created (and, for
 * completeness, by GuardianMessagingService when an FCM data message
 * arrives). The guardian app only reads this collection.
 * [sentAt] is a Firestore server timestamp.
 */
data class NotificationItem(
    @get:Exclude
    var id: String = "",
    var studentId: String = "",
    var title: String = "",
    var body: String = "",
    @ServerTimestamp
    var sentAt: Date? = null
)

/**
 * One guardian link document, written by the scanner app at
 * users/{ownerUid}/guardianLinks/{linkId}:
 *   email:      the guardian's email, lowercased and trimmed, as
 *               given by the madrasa (the key this app resolves
 *               by). The document id should be the same lowercased
 *               email so the Firestore rules can find the link for
 *               downstream reads — see firestore-guardian.rules.
 *   phone:      kept for display/compatibility with older links;
 *               NEVER used for authentication or authorization.
 *   studentIds: the linked students' IDs
 *   fcmTokens:  FCM device tokens, maintained by THIS app with
 *               FieldValue.arrayUnion — never overwrite studentIds
 *               when adding a token.
 *   verified:   guardian-email verification (scanner v1.18):
 *               false = pending, the code has not been entered yet;
 *               true = verified. NULL (field missing) = a link
 *               written before v1.18, grandfathered as verified.
 *               Nullable on purpose: Firestore leaves a missing
 *               Boolean field null, and this app must not treat
 *               old links as pending.
 */
data class GuardianLink(
    var email: String = "",
    var phone: String = "",
    var studentIds: List<String> = emptyList(),
    var fcmTokens: List<String> = emptyList(),
    var verified: Boolean? = null
)

/**
 * A resolved link: the guardian link document plus the owner UID it
 * lives under (taken from the document's parent path, never from a
 * client-supplied value).
 */
data class ResolvedLink(
    val ownerUid: String,
    /** Document id of the guardianLinks document. */
    val linkId: String,
    val link: GuardianLink
)

/** A linked student together with the owner UID whose data it belongs to. */
data class LinkedStudent(
    val ownerUid: String,
    val student: Student
)

/**
 * One exam-routine entry, written by the scanner app at
 * users/{uid}/examRoutines. Contract (scanner app owns the data):
 *   year:     school year, e.g. "2026-2027" (string, as stored)
 *   examName: exam name, e.g. "বার্ষিক পরীক্ষা"
 *   subject:  subject name
 *   date:     "yyyy-MM-dd" in Asia/Dhaka
 *   time:     exam time, as stored (e.g. "সকাল ১০টা")
 * Read-only for guardians; the UI groups by year / examName.
 */
data class ExamRoutine(
    @get:Exclude
    var id: String = "",
    var year: String = "",
    var examName: String = "",
    var subject: String = "",
    var date: String = "",
    var time: String = ""
)

/**
 * A madrasa notice, written by the scanner app at
 * users/{uid}/notices. Contract:
 *   title:     notice title
 *   body:      notice text
 *   createdAt: Firestore server timestamp (may be absent on old docs)
 * Read-only for guardians; listed newest first.
 */
data class MadrasaNotice(
    @get:Exclude
    var id: String = "",
    var title: String = "",
    var body: String = "",
    @ServerTimestamp
    var createdAt: Date? = null
)

/**
 * One homework entry, written by the scanner app at
 * users/{uid}/homework. Contract:
 *   className: class the homework is for (must match the linked
 *              student's className exactly, after trimming)
 *   subject:   subject name
 *   details:   homework text
 *   date:      "yyyy-MM-dd" in Asia/Dhaka
 * Read-only for guardians; shown only for the linked student's class.
 */
data class HomeworkItem(
    @get:Exclude
    var id: String = "",
    var className: String = "",
    var subject: String = "",
    var details: String = "",
    var date: String = ""
)

/**
 * One class-routine entry, written by the scanner app at
 * users/{uid}/classRoutines. Contract:
 *   className: class the entry is for (must match the linked
 *              student's className exactly, after trimming)
 *   dayOfWeek: full Bengali day name, e.g. "শনিবার".."শুক্রবার"
 *   subject:   subject name
 *   time:      class time, as stored
 * Read-only for guardians; grouped by day in Saturday-to-Friday
 * order (see AttendanceStatus.DAY_NAMES).
 */
data class ClassRoutine(
    @get:Exclude
    var id: String = "",
    var className: String = "",
    var dayOfWeek: String = "",
    var subject: String = "",
    var time: String = ""
)

/**
 * One fee record, written by the scanner app at
 * users/{uid}/fees. Contract (scanner app owns the data):
 *   studentId: student id, as stored
 *   kind:      "monthly" (মাসিক বেতন) or "exam" (পরীক্ষা ফি)
 *   monthKey:  "yyyy-MM" the fee belongs to
 *   amount:    amount in BDT (monthly default 500; exam manual)
 *   paid:      true when paid, false when due (বকেয়া)
 *   paidAt:    Firestore timestamp when paid, null when unpaid
 *   updatedAt: Firestore server timestamp of the last write
 * Document id is "{studentId}_{yyyy-MM}_{kind}".
 * Read-only for guardians; shown only for the linked student.
 */
data class FeeRecord(
    @get:Exclude
    var id: String = "",
    var studentId: String = "",
    var kind: String = "",
    var monthKey: String = "",
    var amount: Double = 0.0,
    var paid: Boolean = false,
    var paidAt: Date? = null,
    var updatedAt: Date? = null
)

/**
 * Cloud Functions for the Guardian app — CODE ONLY, not deployed.
 *
 * SUPERSEDED (v1.5): Blaze billing is blocked for this project, so
 * Cloud Functions can never be deployed here. Push notifications now
 * go through the PHP endpoint (fcm-push-backend/notify.php) on the
 * madrasa's hosting + FCM HTTP v1. This file is kept for reference
 * only and is NOT deployed. Do not revive it without also removing
 * the PHP endpoint, or guardians would get every notification twice.
 *
 * Trigger: a new attendance document is created at
 *   users/{uid}/attendance/{docId}
 * by the scanner app (markAttendance uses set() on the fixed document
 * id "{studentId}_{date}", so onCreate fires ONCE per student per day;
 * a repeat scan on the same day overwrites the same document and does
 * NOT trigger again — no duplicate notifications for re-scans).
 *
 * For each guardian link under the same owner whose studentIds
 * contains the scanned student, this function:
 *   1. looks up the student's name,
 *   2. sends an FCM message to the link's fcmTokens (Bengali body:
 *      "আপনার সন্তান [name] আজ [time]-এ হাজির হয়েছে"),
 *   3. writes ONE history document at users/{uid}/notifications/{autoId}
 *      { studentId, title, body, sentAt } so the guardian app's
 *      notification-history list can read it.
 *
 * If a link has no fcmTokens, no message is sent — but the history
 * document is still written, so the in-app list updates.
 * If the student document is missing, the student's ID is used in
 * place of the name.
 *
 * Deploy: see README-GUARDIAN.md (Firebase CLI). Until this function
 * is deployed, no push notification is sent and no history document
 * is written — notifications only update inside the app when the
 * guardian opens it (live Firestore reads), and the history list
 * stays empty.
 */

const { onDocumentCreated } = require("firebase-functions/v2/firestore");
const admin = require("firebase-admin");

admin.initializeApp();
const db = admin.firestore();

function formatDhakaTime(scannedAtMillis) {
  // Same shape as the Android app's "hh:mm a" time format, in
  // Asia/Dhaka. Latin digits, e.g. "10:15 AM".
  return new Intl.DateTimeFormat("en-US", {
    timeZone: "Asia/Dhaka",
    hour: "2-digit",
    minute: "2-digit",
    hour12: true,
  }).format(new Date(scannedAtMillis));
}

exports.onAttendanceCreated = onDocumentCreated(
  "users/{uid}/attendance/{docId}",
  async (event) => {
    const uid = event.params.uid;
    const snap = event.data;
    if (!snap) return;
    const attendance = snap.data() || {};
    const studentId = attendance.studentId;
    const scannedAt = attendance.scannedAt;
    if (!studentId) return;

    const timeText = formatDhakaTime(
      typeof scannedAt === "number" ? scannedAt : Date.now()
    );

    // Student name (fallback: the student ID).
    let studentName = studentId;
    try {
      const studentDoc = await db
        .collection("users").doc(uid)
        .collection("students").doc(studentId)
        .get();
      if (studentDoc.exists) {
        const data = studentDoc.data() || {};
        if (data.name) studentName = data.name;
      }
    } catch (e) {
      console.error("onAttendanceCreated: student lookup failed", e);
    }

    const title = "হাজিরা";
    const body = `আপনার সন্তান ${studentName} আজ ${timeText}-এ হাজির হয়েছে`;

    // Guardian links for this owner that include this student.
    // guardianLinks docs: { phone, studentIds[], fcmTokens[] }.
    let links = [];
    try {
      const linksSnap = await db
        .collection("users").doc(uid)
        .collection("guardianLinks")
        .where("studentIds", "array-contains", studentId)
        .get();
      links = linksSnap.docs.map((d) => d.data() || {});
    } catch (e) {
      console.error("onAttendanceCreated: guardianLinks lookup failed", e);
      return;
    }
    if (links.length === 0) return;

    // One history document per link, so each guardian's history is
    // written even when several links exist (same content, one per
    // guardian household/number).
    const notificationsRef = db
      .collection("users").doc(uid)
      .collection("notifications");
    for (const link of links) {
      const tokens = Array.isArray(link.fcmTokens)
        ? link.fcmTokens.filter((t) => typeof t === "string" && t.length > 0)
        : [];

      if (tokens.length > 0) {
        try {
          await admin.messaging().sendEachForMulticast({
            tokens,
            notification: { title, body },
            data: {
              ownerUid: uid,
              studentId: String(studentId),
              title,
              body,
              type: "attendance",
            },
          });
        } catch (e) {
          console.error("onAttendanceCreated: FCM send failed", e);
        }
      }

      try {
        await notificationsRef.add({
          studentId: String(studentId),
          title,
          body,
          sentAt: admin.firestore.FieldValue.serverTimestamp(),
        });
      } catch (e) {
        console.error("onAttendanceCreated: history write failed", e);
      }
    }
  }
);

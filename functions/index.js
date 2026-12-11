const { onCall, HttpsError } = require("firebase-functions/v2/https");
const { defineSecret } = require("firebase-functions/params");
const {
  onDocumentCreated,
  onDocumentUpdated,
} = require("firebase-functions/v2/firestore");
const { initializeApp } = require("firebase-admin/app");
const { getFirestore, FieldValue } = require("firebase-admin/firestore");
const { getMessaging } = require("firebase-admin/messaging");
const { RtcTokenBuilder, RtcRole } = require("agora-token");

initializeApp();

const DATABASE_ID = "ai-studio-android-79128333-39ce-412d-9b3a-e9d7a7a65a6a";
const db = getFirestore(DATABASE_ID);

const agoraAppIdSecret = defineSecret("AGORA_APP_ID");
const agoraAppCertSecret = defineSecret("AGORA_APP_CERTIFICATE");

/**
 * Generates an Agora RTC token ONLY for an ACCEPTED ONLINE booking
 * where the caller is either the patient or the doctor.
 * Secrets AGORA_APP_ID and AGORA_APP_CERTIFICATE stay strictly on the server.
 */
exports.generateAgoraToken = onCall(
  { secrets: [agoraAppIdSecret, agoraAppCertSecret] },
  async (request) => {
  if (!request.auth) {
    throw new HttpsError("unauthenticated", "Authentication is required.");
  }

  const bookingId = request.data?.bookingId;
  if (typeof bookingId !== "string" || !bookingId.trim()) {
    throw new HttpsError("invalid-argument", "bookingId is required.");
  }

  const bookingSnap = await db.collection("bookings").doc(bookingId).get();
  if (!bookingSnap.exists) {
    throw new HttpsError("not-found", "Booking not found.");
  }

  const booking = bookingSnap.data();
  const callerUid = request.auth.uid;

  if (callerUid !== booking.patientId && callerUid !== booking.doctorId) {
    throw new HttpsError(
      "permission-denied",
      "Only the patient or assigned doctor can join this consultation."
    );
  }

  if (booking.consultationType !== "ONLINE") {
    throw new HttpsError(
      "failed-precondition",
      "Video calls are only supported for ONLINE consultations."
    );
  }

  if (booking.status !== "ACCEPTED") {
    throw new HttpsError(
      "failed-precondition",
      "Video consultation can only start after the doctor accepts the booking."
    );
  }

  const appId = (agoraAppIdSecret.value() || process.env.AGORA_APP_ID || "").trim();
  const appCertificate = (agoraAppCertSecret.value() || process.env.AGORA_APP_CERTIFICATE || "").trim();
  if (!appId || !appCertificate) {
    throw new HttpsError(
      "failed-precondition",
      "Agora credentials are not configured on Cloud Functions."
    );
  }

  const channelName = booking.videoChannelName || `hc_room_${bookingId}`;
  const agoraNumericUid = callerUid === booking.patientId ? 1001 : 2002;
  const privilegeExpiredTs = Math.floor(Date.now() / 1000) + 3600;

  const token = RtcTokenBuilder.buildTokenWithUid(
    appId,
    appCertificate,
    channelName,
    agoraNumericUid,
    RtcRole.PUBLISHER,
    privilegeExpiredTs,
    privilegeExpiredTs
  );

  return {
    token,
    appId,
    channelName,
    uid: agoraNumericUid,
    expiresAt: privilegeExpiredTs,
  };
  }
);

async function sendUserNotification({ userId, title, message, type, bookingId }) {
  await db.collection("notifications").add({
    userId,
    title,
    message,
    type,
    bookingId: bookingId || "",
    read: false,
    createdAt: FieldValue.serverTimestamp(),
    updatedAt: FieldValue.serverTimestamp(),
  });

  const userDoc = await db.collection("users").doc(userId).get();
  const fcmToken = userDoc.exists ? userDoc.data()?.fcmToken : null;
  if (fcmToken) {
    await getMessaging().send({
      token: fcmToken,
      notification: { title, body: message },
      data: { type, bookingId: bookingId || "" },
    });
  }
}

exports.onBookingCreated = onDocumentCreated(
  { document: "bookings/{bookingId}", database: DATABASE_ID },
  async (event) => {
    const booking = event.data?.data();
    const bookingId = event.params.bookingId;
    if (!booking) return;

    await sendUserNotification({
      userId: booking.doctorId,
      title: "New Consultation Request",
      message: `${booking.patientName} requested a ${booking.consultationType} consult on ${booking.appointmentDate} at ${booking.timeSlot}.`,
      type: "BOOKING_SUBMITTED",
      bookingId,
    });
  }
);

exports.onBookingUpdated = onDocumentUpdated(
  { document: "bookings/{bookingId}", database: DATABASE_ID },
  async (event) => {
    const before = event.data?.before?.data();
    const after = event.data?.after?.data();
    const bookingId = event.params.bookingId;
    if (!before || !after || before.status === after.status) return;

    if (after.status === "ACCEPTED") {
      await sendUserNotification({
        userId: after.patientId,
        title: "Appointment Accepted",
        message: `${after.doctorName} accepted your ${after.consultationType.toLowerCase()} appointment for ${after.appointmentDate} at ${after.timeSlot}.`,
        type: after.consultationType === "ONLINE" ? "VIDEO_READY" : "BOOKING_ACCEPTED",
        bookingId,
      });
    } else if (after.status === "REJECTED") {
      await sendUserNotification({
        userId: after.patientId,
        title: "Appointment Declined",
        message: `${after.doctorName} could not accept your slot (${after.rejectionReason || "Slot unavailable"}). Demo payment refunded.`,
        type: "BOOKING_REJECTED",
        bookingId,
      });
    } else if (after.status === "CANCELLED") {
      await sendUserNotification({
        userId: after.doctorId,
        title: "Appointment Cancelled",
        message: `${after.patientName} cancelled booking #${bookingId} for ${after.appointmentDate} at ${after.timeSlot}.`,
        type: "BOOKING_CANCELLED",
        bookingId,
      });
    }
  }
);

exports.onPrescriptionCreated = onDocumentCreated(
  { document: "prescriptions/{prescriptionId}", database: DATABASE_ID },
  async (event) => {
    const rx = event.data?.data();
    if (!rx) return;

    await sendUserNotification({
      userId: rx.patientId,
      title: "New Prescription Added",
      message: `${rx.doctorName} shared a new prescription: ${rx.title}.`,
      type: "PRESCRIPTION_READY",
      bookingId: rx.bookingId || "",
    });
  }
);

exports.onMedicalReportCreated = onDocumentCreated(
  { document: "medicalReports/{reportId}", database: DATABASE_ID },
  async (event) => {
    const report = event.data?.data();
    if (!report || report.uploaderRole === "PATIENT") return;

    await sendUserNotification({
      userId: report.patientId,
      title: "New Lab Report Available",
      message: `Your diagnostic report "${report.title}" is now ready to view.`,
      type: "REPORT_READY",
      bookingId: report.bookingId || "",
    });
  }
);

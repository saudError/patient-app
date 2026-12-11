const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const PATIENT_UID = "patient_alice_123";
const OTHER_PATIENT_UID = "patient_bob_456";
const DOCTOR_UID = "doctor_mehta_789";
const LAB_UID = "lab_thyrocare_101";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function tsNowMinus(ms = 2000) {
  return new Date(Date.now() - ms);
}

async function seedDoctor(dbContext) {
  const now = tsNowMinus(10000);
  await dbContext.collection("doctors").doc(DOCTOR_UID).set({
    userId: DOCTOR_UID,
    name: "Dr. Ananya Mehta",
    qualifications: "BHMS, MD (Hom.)",
    specialization: "Skin, Hair & Chronic Allergies",
    shortTags: "Skin · Hair",
    experienceYears: 12,
    regNumber: "CCH-44129",
    about: "Classical homeopathy specialist with 12+ years of clinical experience.",
    photoUrl: "",
    clinicName: "Mehta Classical Homeo Clinic",
    clinicAddress: "Shop 14, Indiranagar 100ft Rd, Bengaluru 560038",
    cityArea: "Bengaluru",
    clinicLatitude: 12.9784,
    clinicLongitude: 77.6408,
    feePhysical: 600,
    feeOnline: 450,
    rating: 4.9,
    reviewCount: 42,
    verified: true,
    availableToday: true,
    supportsPhysical: true,
    supportsOnline: true,
    specializations: ["Skin & Eczema", "Hair Fall", "Allergies"],
    availableSlots: ["09:30 AM", "11:00 AM", "04:00 PM"],
    createdAt: now,
    updatedAt: now,
  });
}

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: emulatorHost,
      port: emulatorPort,
    },
  });
});

after(async () => {
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

test("Unauthenticated users cannot read or write any collection", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("doctors").get());
  await assertFails(unauthDb.collection("patients").doc(PATIENT_UID).get());
  await assertFails(unauthDb.collection("bookings").where("patientId", "==", PATIENT_UID).get());
  await assertFails(unauthDb.collection("users").doc(PATIENT_UID).set({
    userId: PATIENT_UID,
    role: "PATIENT",
    name: "Alice",
    createdAt: tsNowMinus(),
    updatedAt: tsNowMinus(),
  }));
});

test("/users/{uid}: patient creates own account, blocks role escalation and cross-user reads", async () => {
  const aliceDb = testEnv.authenticatedContext(PATIENT_UID).firestore();
  const bobDb = testEnv.authenticatedContext(OTHER_PATIENT_UID).firestore();
  const now = tsNowMinus(5000);

  // Invalid/unknown role escalation denied on create
  await assertFails(
    aliceDb.collection("users").doc(PATIENT_UID).set({
      userId: PATIENT_UID,
      role: "ADMIN",
      name: "Alice",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Valid create
  await assertSucceeds(
    aliceDb.collection("users").doc(PATIENT_UID).set({
      userId: PATIENT_UID,
      role: "PATIENT",
      name: "Alice Sharma",
      email: "alice@example.com",
      phone: "+919876543210",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Partial update on allowed keys
  await assertSucceeds(
    aliceDb.collection("users").doc(PATIENT_UID).update({
      fcmToken: "fcm_token_xyz",
      updatedAt: tsNowMinus(500),
    })
  );

  // Cannot escalate role on update
  await assertFails(
    aliceDb.collection("users").doc(PATIENT_UID).update({
      role: "DOCTOR",
      updatedAt: tsNowMinus(300),
    })
  );

  // Unfiltered list or cross-user read denied
  await assertFails(bobDb.collection("users").doc(PATIENT_UID).get());
  await assertFails(aliceDb.collection("users").get());
});

test("/patients/{uid}: PII isolation, dynamic GPS updates, and timestamp bounds", async () => {
  const aliceDb = testEnv.authenticatedContext(PATIENT_UID).firestore();
  const bobDb = testEnv.authenticatedContext(OTHER_PATIENT_UID).firestore();
  const now = tsNowMinus(5000);

  await assertSucceeds(
    aliceDb.collection("patients").doc(PATIENT_UID).set({
      userId: PATIENT_UID,
      name: "Alice Sharma",
      age: 29,
      gender: "Female",
      phone: "+919876543210",
      email: "alice@example.com",
      cityArea: "Bengaluru",
      currentLatitude: 12.9716,
      currentLongitude: 77.5946,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Dynamic GPS location update allowed for own profile
  await assertSucceeds(
    aliceDb.collection("patients").doc(PATIENT_UID).update({
      currentLatitude: 12.9801,
      currentLongitude: 77.6412,
      cityArea: "Indiranagar, Bengaluru",
      locationUpdatedAt: tsNowMinus(1000),
      updatedAt: tsNowMinus(1000),
    })
  );

  // Future timestamp rejected
  await assertFails(
    aliceDb.collection("patients").doc(PATIENT_UID).update({
      currentLatitude: 12.99,
      currentLongitude: 77.65,
      updatedAt: new Date(Date.now() + 60000),
    })
  );

  // Out-of-bounds latitude rejected
  await assertFails(
    aliceDb.collection("patients").doc(PATIENT_UID).update({
      currentLatitude: 120.5,
      updatedAt: tsNowMinus(500),
    })
  );

  // Cross-user read/write denied
  await assertFails(bobDb.collection("patients").doc(PATIENT_UID).get());
  await assertFails(aliceDb.collection("patients").get());
});

test("/doctors/{doctorId}: static clinic location protected from patients; reviews work", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await seedDoctor(ctx.firestore());
  });

  const aliceDb = testEnv.authenticatedContext(PATIENT_UID).firestore();
  const doctorDb = testEnv.authenticatedContext(DOCTOR_UID).firestore();

  // Patient can list & get doctors
  await assertSucceeds(aliceDb.collection("doctors").get());
  await assertSucceeds(aliceDb.collection("doctors").doc(DOCTOR_UID).get());

  // Patient CANNOT overwrite static clinic coordinates or create fake doctors
  await assertFails(
    aliceDb.collection("doctors").doc(DOCTOR_UID).update({
      clinicLatitude: 19.076,
      clinicLongitude: 72.8777,
      updatedAt: tsNowMinus(),
    })
  );
  await assertFails(
    aliceDb.collection("doctors").doc("fake_doc").set({
      userId: "fake_doc",
      name: "Dr. Fake",
      qualifications: "BHMS",
      specialization: "General",
      clinicName: "Fake Clinic",
      clinicAddress: "Anywhere Rd",
      clinicLatitude: 10.0,
      clinicLongitude: 20.0,
      feePhysical: 100,
      feeOnline: 100,
      verified: true,
      createdAt: tsNowMinus(),
      updatedAt: tsNowMinus(),
    })
  );

  // Doctor can manually edit own clinic coordinates (verified remains locked)
  await assertSucceeds(
    doctorDb.collection("doctors").doc(DOCTOR_UID).update({
      clinicLatitude: 12.9799,
      clinicLongitude: 77.641,
      clinicAddress: "New Indiranagar Clinic Rd, Bengaluru",
      updatedAt: tsNowMinus(500),
    })
  );

  // Patient can read and post a review
  await assertSucceeds(
    aliceDb.collection("doctors").doc(DOCTOR_UID).collection("reviews").doc("rev_1").set({
      doctorId: DOCTOR_UID,
      patientId: PATIENT_UID,
      patientName: "Alice Sharma",
      rating: 5,
      comment: "Very thorough case taking and gentle remedies.",
      createdAt: tsNowMinus(500),
    })
  );
  await assertSucceeds(
    aliceDb.collection("doctors").doc(DOCTOR_UID).collection("reviews").get()
  );
});

test("/bookings & /doctorAvailability: atomic booking locks slot, blocks double-booking & auto-accept, and enforces status transitions", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await seedDoctor(ctx.firestore());
  });

  const aliceDb = testEnv.authenticatedContext(PATIENT_UID).firestore();
  const bobDb = testEnv.authenticatedContext(OTHER_PATIENT_UID).firestore();
  const doctorDb = testEnv.authenticatedContext(DOCTOR_UID).firestore();
  const now = tsNowMinus(5000);

  const slotKey = `${DOCTOR_UID}_2026-12-10_0930AM`;
  const bookingId = "bk_001";

  const validBooking = {
    patientId: PATIENT_UID,
    doctorId: DOCTOR_UID,
    patientName: "Alice Sharma",
    patientAge: 29,
    patientGender: "Female",
    patientPhone: "+919876543210",
    doctorName: "Dr. Ananya Mehta",
    doctorQualifications: "BHMS, MD (Hom.)",
    doctorSpecialization: "Skin & Hair",
    consultationType: "ONLINE",
    clinicName: "Mehta Classical Homeo Clinic",
    clinicAddress: "Shop 14, Indiranagar 100ft Rd, Bengaluru 560038",
    clinicLatitude: 12.9784,
    clinicLongitude: 77.6408,
    appointmentDate: "2026-12-10",
    timeSlot: "09:30 AM",
    slotKey,
    symptoms: "Recurring eczema flare-up on forearms for 3 weeks.",
    medicalHistory: "Dust allergy since childhood",
    attachmentUrls: [],
    consultationFee: 450,
    paymentStatus: "DEMO_PAID",
    paymentMethod: "DEMO_SIMULATED",
    status: "PENDING",
    videoChannelName: `hc_room_${bookingId}`,
    createdAt: now,
    updatedAt: now,
  };

  // Auto-accept on create MUST fail
  await assertFails(
    aliceDb.collection("bookings").doc("bk_auto").set({
      ...validBooking,
      status: "ACCEPTED",
      videoChannelName: "hc_room_bk_auto",
    })
  );

  // Unpaid create MUST fail
  await assertFails(
    aliceDb.collection("bookings").doc("bk_unpaid").set({
      ...validBooking,
      paymentStatus: "UNPAID",
      videoChannelName: "hc_room_bk_unpaid",
    })
  );

  // Atomic batch write: create booking + lock slot
  const batch = aliceDb.batch();
  batch.set(aliceDb.collection("bookings").doc(bookingId), validBooking);
  batch.set(aliceDb.collection("doctorAvailability").doc(slotKey), {
    doctorId: DOCTOR_UID,
    dateLabel: "2026-12-10",
    timeSlot: "09:30 AM",
    booked: true,
    bookingId,
    lockedByUid: PATIENT_UID,
    updatedAt: now,
  });
  await assertSucceeds(batch.commit());

  // Second patient attempting to book the exact same slotKey MUST fail
  const doubleBatch = bobDb.batch();
  doubleBatch.set(bobDb.collection("bookings").doc("bk_002"), {
    ...validBooking,
    patientId: OTHER_PATIENT_UID,
    patientName: "Bob",
    videoChannelName: "hc_room_bk_002",
  });
  doubleBatch.set(bobDb.collection("doctorAvailability").doc(slotKey), {
    doctorId: DOCTOR_UID,
    dateLabel: "2026-12-10",
    timeSlot: "09:30 AM",
    booked: true,
    bookingId: "bk_002",
    lockedByUid: OTHER_PATIENT_UID,
    updatedAt: tsNowMinus(1000),
  });
  await assertFails(doubleBatch.commit());

  // Scoped patient & doctor queries succeed; unfiltered list & cross-user read fail
  await assertSucceeds(aliceDb.collection("bookings").where("patientId", "==", PATIENT_UID).get());
  await assertSucceeds(doctorDb.collection("bookings").where("doctorId", "==", DOCTOR_UID).get());
  await assertSucceeds(aliceDb.collection("doctorAvailability").where("doctorId", "==", DOCTOR_UID).get());
  await assertFails(aliceDb.collection("bookings").get());
  await assertFails(bobDb.collection("bookings").doc(bookingId).get());

  // Patient CANNOT accept their own booking
  await assertFails(
    aliceDb.collection("bookings").doc(bookingId).update({
      status: "ACCEPTED",
      updatedAt: tsNowMinus(500),
    })
  );

  // Doctor manually accepts booking
  await assertSucceeds(
    doctorDb.collection("bookings").doc(bookingId).update({
      status: "ACCEPTED",
      updatedAt: tsNowMinus(400),
    })
  );

  // Patient cancels booking & releases slot atomically
  const cancelBatch = aliceDb.batch();
  cancelBatch.update(aliceDb.collection("bookings").doc(bookingId), {
    status: "CANCELLED",
    paymentStatus: "REFUNDED",
    updatedAt: tsNowMinus(200),
  });
  cancelBatch.update(aliceDb.collection("doctorAvailability").doc(slotKey), {
    booked: false,
    updatedAt: tsNowMinus(200),
  });
  await assertSucceeds(cancelBatch.commit());

  // Terminal CANCELLED booking cannot be changed back to ACCEPTED
  await assertFails(
    doctorDb.collection("bookings").doc(bookingId).update({
      status: "ACCEPTED",
      updatedAt: tsNowMinus(100),
    })
  );
});

test("/prescriptions, /medicalReports, /notifications, /labBookings security checks", async () => {
  const aliceDb = testEnv.authenticatedContext(PATIENT_UID).firestore();
  const bobDb = testEnv.authenticatedContext(OTHER_PATIENT_UID).firestore();
  const doctorDb = testEnv.authenticatedContext(DOCTOR_UID).firestore();
  const labDb = testEnv.authenticatedContext(LAB_UID).firestore();
  const now = tsNowMinus(5000);

  // Prescription: patient cannot create; doctor creates; patient reads scoped
  await assertFails(
    aliceDb.collection("prescriptions").doc("rx_1").set({
      patientId: PATIENT_UID,
      doctorId: DOCTOR_UID,
      doctorName: "Dr. Ananya Mehta",
      title: "Self Prescription",
      remedies: "Arsenicum Album 30C",
      dosage: "3 drops BID",
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(
    doctorDb.collection("prescriptions").doc("rx_1").set({
      patientId: PATIENT_UID,
      doctorId: DOCTOR_UID,
      bookingId: "bk_001",
      doctorName: "Dr. Ananya Mehta",
      title: "Eczema Care Plan",
      remedies: "Sulphur 200C, Graphites 30C",
      dosage: "4 globules twice daily",
      notes: "Avoid strong perfumes",
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(aliceDb.collection("prescriptions").where("patientId", "==", PATIENT_UID).get());
  await assertFails(bobDb.collection("prescriptions").doc("rx_1").get());

  // Medical reports: patient uploads & deletes own, cross-user denied
  await assertSucceeds(
    aliceDb.collection("medicalReports").doc("rep_1").set({
      patientId: PATIENT_UID,
      uploadedByUid: PATIENT_UID,
      uploaderRole: "PATIENT",
      bookingId: "bk_001",
      title: "IgE Allergy Panel",
      reportType: "LAB_REPORT",
      fileUrl: "https://storage.googleapis.com/example/rep_1.pdf",
      fileName: "ige_panel.pdf",
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(aliceDb.collection("medicalReports").where("patientId", "==", PATIENT_UID).get());
  await assertFails(bobDb.collection("medicalReports").doc("rep_1").get());
  await assertSucceeds(aliceDb.collection("medicalReports").doc("rep_1").delete());

  // Notifications: owner creates, lists, marks read, deletes
  await assertSucceeds(
    aliceDb.collection("notifications").doc("notif_1").set({
      userId: PATIENT_UID,
      title: "Booking Submitted",
      message: "Your consultation request was sent to Dr. Ananya Mehta.",
      type: "BOOKING_SUBMITTED",
      bookingId: "bk_001",
      read: false,
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(aliceDb.collection("notifications").where("userId", "==", PATIENT_UID).get());
  await assertSucceeds(aliceDb.collection("notifications").doc("notif_1").update({
    read: true,
    updatedAt: tsNowMinus(100),
  }));
  await assertFails(bobDb.collection("notifications").doc("notif_1").get());

  // Future Lab Partner collections parity
  await assertSucceeds(
    labDb.collection("labPartners").doc(LAB_UID).set({
      userId: LAB_UID,
      name: "Holistic Diagnostics Lab",
      address: "MG Road, Bengaluru",
      cityArea: "MG Road",
      latitude: 12.975,
      longitude: 77.606,
      verified: false,
      rating: 0,
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(aliceDb.collection("labPartners").get());
  await assertSucceeds(
    aliceDb.collection("labBookings").doc("lb_1").set({
      patientId: PATIENT_UID,
      labPartnerId: LAB_UID,
      patientName: "Alice Sharma",
      labName: "Holistic Diagnostics Lab",
      testName: "CBC + Thyroid Profile",
      fee: 799,
      pickupDate: "2026-12-12",
      pickupSlot: "08:00 AM",
      paymentStatus: "DEMO_PAID",
      status: "PENDING",
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(aliceDb.collection("labBookings").where("patientId", "==", PATIENT_UID).get());
  await assertFails(bobDb.collection("labBookings").doc("lb_1").get());
});

test("Partner App parity: doctor registration with shortTags list, self-verification block, and cross-app notifications", async () => {
  const doctorDb = testEnv.authenticatedContext(DOCTOR_UID).firestore();
  const aliceDb = testEnv.authenticatedContext(PATIENT_UID).firestore();
  const bobDb = testEnv.authenticatedContext(OTHER_PATIENT_UID).firestore();
  const now = tsNowMinus(5000);

  // Self-verifying doctor on create MUST fail
  await assertFails(
    doctorDb.collection("doctors").doc(DOCTOR_UID).set({
      userId: DOCTOR_UID,
      name: "Dr. Partner",
      clinicName: "Partner Homeo Clinic",
      clinicAddress: "12 MG Road, Bengaluru",
      clinicLatitude: 12.97,
      clinicLongitude: 77.61,
      shortTags: ["Skin", "Allergy"],
      verified: true,
      rating: 0,
      reviewCount: 0,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Partner doctor create with shortTags as List<String>, verified=false, feePhysical/feeOnline succeeds
  await assertSucceeds(
    doctorDb.collection("doctors").doc(DOCTOR_UID).set({
      userId: DOCTOR_UID,
      name: "Dr. Partner",
      clinicName: "Partner Homeo Clinic",
      clinicAddress: "12 MG Road, Bengaluru",
      clinicLatitude: 12.97,
      clinicLongitude: 77.61,
      shortTags: ["Skin", "Allergy"],
      feePhysical: 500,
      feeOnline: 350,
      verified: false,
      rating: 0,
      reviewCount: 0,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Patient can list and read Partner doctor
  await assertSucceeds(aliceDb.collection("doctors").get());
  await assertSucceeds(aliceDb.collection("doctors").doc(DOCTOR_UID).get());

  // Partner doctor sends cross-user notification to Patient
  await assertSucceeds(
    doctorDb.collection("notifications").doc("notif_partner_1").set({
      userId: PATIENT_UID,
      senderUid: DOCTOR_UID,
      type: "BOOKING_ACCEPTED",
      title: "Appointment Confirmed",
      message: "Dr. Partner accepted your consultation.",
      bookingId: "bk_partner_1",
      read: false,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Impersonating another senderUid fails
  await assertFails(
    bobDb.collection("notifications").doc("notif_spoof").set({
      userId: PATIENT_UID,
      senderUid: DOCTOR_UID,
      type: "BOOKING_ACCEPTED",
      title: "Spoof",
      message: "Fake doctor message",
      read: false,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Medical report: patient uploads, partner doctor reads, unrelated patient denied
  await assertSucceeds(
    aliceDb.collection("medicalReports").doc("rep_partner_1").set({
      patientId: PATIENT_UID,
      uploadedByUid: PATIENT_UID,
      uploaderRole: "PATIENT",
      title: "Blood CBC",
      reportType: "LAB_REPORT",
      fileUrl: "https://storage.googleapis.com/example/cbc.pdf",
      fileName: "cbc.pdf",
      sharedWithDoctorIds: [DOCTOR_UID],
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(doctorDb.collection("medicalReports").doc("rep_partner_1").get());
  await assertFails(bobDb.collection("medicalReports").doc("rep_partner_1").get());

  // Partner booking lifecycle: Patient creates -> Doctor accepts with videoChannelName -> completes
  const bkPartnerId = "bk_partner_flow_1";
  await assertSucceeds(
    aliceDb.collection("bookings").doc(bkPartnerId).set({
      patientId: PATIENT_UID,
      doctorId: DOCTOR_UID,
      patientName: "Alice Sharma",
      doctorName: "Dr. Partner",
      consultationType: "ONLINE",
      clinicName: "Partner Homeo Clinic",
      clinicAddress: "12 MG Road, Bengaluru",
      clinicLatitude: 12.97,
      clinicLongitude: 77.61,
      appointmentDate: "2026-12-15",
      timeSlot: "11:00 AM",
      slotKey: `${DOCTOR_UID}_2026-12-15_1100AM`,
      symptoms: "Seasonal allergy",
      consultationFee: 350,
      paymentStatus: "DEMO_PAID",
      paymentMethod: "DEMO_SIMULATED",
      status: "PENDING",
      videoChannelName: `hc_room_${bkPartnerId}`,
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(
    doctorDb.collection("bookings").doc(bkPartnerId).update({
      status: "ACCEPTED",
      videoChannelName: `hc_room_${bkPartnerId}`,
      updatedAt: tsNowMinus(200),
    })
  );
  await assertSucceeds(
    doctorDb.collection("bookings").doc(bkPartnerId).update({
      status: "COMPLETED",
      updatedAt: tsNowMinus(100),
    })
  );

  // Partner doctor rejection with refund
  const bkRejectId = "bk_partner_reject_1";
  await assertSucceeds(
    aliceDb.collection("bookings").doc(bkRejectId).set({
      patientId: PATIENT_UID,
      doctorId: DOCTOR_UID,
      patientName: "Alice Sharma",
      consultationType: "PHYSICAL",
      appointmentDate: "2026-12-16",
      timeSlot: "04:00 PM",
      fee: 500,
      paymentStatus: "DEMO_PAID",
      status: "PENDING",
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(
    doctorDb.collection("bookings").doc(bkRejectId).update({
      status: "REJECTED",
      rejectionReason: "Clinic closed for emergency",
      paymentStatus: "REFUNDED",
      updatedAt: tsNowMinus(50),
    })
  );
});


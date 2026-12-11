package com.example.data.repository

import android.content.Context
import android.net.Uri
import com.example.R
import com.example.data.firebase.OperationType
import com.example.data.firebase.handleFirestoreError
import com.example.data.model.Booking
import com.example.data.model.BookingStatus
import com.example.data.model.ConsultationType
import com.example.data.model.DoctorProfile
import com.example.data.model.MedicalReport
import com.example.data.model.NotificationItem
import com.example.data.model.PatientProfile
import com.example.data.model.PaymentMethod
import com.example.data.model.Prescription
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import com.google.firebase.storage.storage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.util.UUID

class PatientBookingRepository(
    private val db: FirebaseFirestore
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private val auth = Firebase.auth
    private val storage = Firebase.storage

    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("Please sign in to access your appointments and reports.")

    fun observePatientBookings(uid: String): Flow<List<Booking>> = flow {
        if (uid.isBlank()) {
            emit(emptyList())
            return@flow
        }
        val path = "bookings"
        emitAll(
            db.collection(path)
                .whereEqualTo("patientId", uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.documents.mapNotNull { it.toBookingSafe() }
                        .sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observePrescriptions(uid: String): Flow<List<Prescription>> = flow {
        if (uid.isBlank()) {
            emit(emptyList())
            return@flow
        }
        val path = "prescriptions"
        emitAll(
            db.collection(path)
                .whereEqualTo("patientId", uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.documents.mapNotNull { it.toPrescriptionSafe() }
                        .sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeMedicalReports(uid: String): Flow<List<MedicalReport>> = flow {
        if (uid.isBlank()) {
            emit(emptyList())
            return@flow
        }
        val path = "medicalReports"
        emitAll(
            db.collection(path)
                .whereEqualTo("patientId", uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.documents.mapNotNull { it.toMedicalReportSafe() }
                        .sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeNotifications(uid: String): Flow<List<NotificationItem>> = flow {
        if (uid.isBlank()) {
            emit(emptyList())
            return@flow
        }
        val path = "notifications"
        emitAll(
            db.collection(path)
                .whereEqualTo("userId", uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.documents.mapNotNull { it.toNotificationSafe() }
                        .sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    private fun Map<String, Any?>.str(key: String, default: String = ""): String = when (val v = this[key]) {
        is String -> v.ifBlank { default }
        is List<*> -> v.mapNotNull { it?.toString()?.trim()?.takeIf(String::isNotEmpty) }
            .joinToString(", ")
            .ifBlank { default }
        else -> default
    }

    private fun Map<String, Any?>.numInt(key: String, default: Int = 0): Int = when (val v = this[key]) {
        is Number -> v.toInt()
        is String -> v.trim().toIntOrNull() ?: default
        else -> default
    }

    private fun Map<String, Any?>.numDouble(key: String, default: Double = 0.0): Double = when (val v = this[key]) {
        is Number -> v.toDouble()
        is String -> v.trim().toDoubleOrNull() ?: default
        else -> default
    }

    private fun Map<String, Any?>.strList(key: String): List<String> = when (val v = this[key]) {
        is List<*> -> v.mapNotNull { it?.toString()?.trim()?.takeIf(String::isNotEmpty) }
        else -> emptyList()
    }

    private fun Map<String, Any?>.ts(key: String): com.google.firebase.Timestamp? =
        this[key] as? com.google.firebase.Timestamp

    private fun DocumentSnapshot.toBookingSafe(): Booking? = runCatching {
        val d = getData(DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) ?: return null
        val fee = if (d["consultationFee"] != null) d.numInt("consultationFee") else d.numInt("fee")
        Booking(
            id = id,
            patientId = d.str("patientId"),
            doctorId = d.str("doctorId"),
            patientName = d.str("patientName"),
            patientAge = d.numInt("patientAge"),
            patientGender = d.str("patientGender"),
            patientPhone = d.str("patientPhone"),
            doctorName = d.str("doctorName"),
            doctorPhotoUrl = d.str("doctorPhotoUrl"),
            doctorQualifications = d.str("doctorQualifications"),
            doctorSpecialization = d.str("doctorSpecialization"),
            consultationType = d.str("consultationType", "PHYSICAL"),
            clinicName = d.str("clinicName"),
            clinicAddress = d.str("clinicAddress"),
            clinicLatitude = d.numDouble("clinicLatitude"),
            clinicLongitude = d.numDouble("clinicLongitude"),
            appointmentDate = d.str("appointmentDate"),
            timeSlot = d.str("timeSlot"),
            slotKey = d.str("slotKey"),
            symptoms = d.str("symptoms"),
            medicalHistory = d.str("medicalHistory"),
            attachmentUrls = d.strList("attachmentUrls"),
            consultationFee = fee,
            paymentStatus = d.str("paymentStatus", "DEMO_PAID"),
            paymentMethod = d.str("paymentMethod", "DEMO_SIMULATED"),
            status = d.str("status", "PENDING"),
            videoChannelName = d.str("videoChannelName"),
            rejectionReason = d.str("rejectionReason"),
            createdAt = d.ts("createdAt"),
            updatedAt = d.ts("updatedAt")
        )
    }.getOrNull()

    private fun DocumentSnapshot.toPrescriptionSafe(): Prescription? = runCatching {
        val d = getData(DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) ?: return null
        Prescription(
            id = id,
            patientId = d.str("patientId"),
            doctorId = d.str("doctorId"),
            bookingId = d.str("bookingId"),
            doctorName = d.str("doctorName"),
            title = d.str("title"),
            remedies = d.str("remedies"),
            dosage = d.str("dosage"),
            notes = d.str("notes"),
            fileUrl = d.str("fileUrl"),
            createdAt = d.ts("createdAt"),
            updatedAt = d.ts("updatedAt")
        )
    }.getOrNull()

    private fun DocumentSnapshot.toMedicalReportSafe(): MedicalReport? = runCatching {
        val d = getData(DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) ?: return null
        MedicalReport(
            id = id,
            patientId = d.str("patientId"),
            uploadedByUid = d.str("uploadedByUid"),
            uploaderRole = d.str("uploaderRole", "PATIENT"),
            bookingId = d.str("bookingId"),
            labBookingId = d.str("labBookingId"),
            title = d.str("title"),
            reportType = d.str("reportType", "LAB_REPORT"),
            fileUrl = d.str("fileUrl"),
            fileName = d.str("fileName"),
            createdAt = d.ts("createdAt"),
            updatedAt = d.ts("updatedAt")
        )
    }.getOrNull()

    private fun DocumentSnapshot.toNotificationSafe(): NotificationItem? = runCatching {
        val d = getData(DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) ?: return null
        NotificationItem(
            id = id,
            userId = d.str("userId"),
            title = d.str("title"),
            message = d.str("message"),
            type = d.str("type", "BOOKING_SUBMITTED"),
            bookingId = d.str("bookingId"),
            read = d["read"] as? Boolean ?: false,
            createdAt = d.ts("createdAt"),
            updatedAt = d.ts("updatedAt")
        )
    }.getOrNull()

    suspend fun uploadPatientPhoto(uri: Uri): Result<String> {
        return try {
            val uid = requireUserId()
            val fileId = UUID.randomUUID().toString()
            val ref = storage.reference.child("patient_photos/$uid/$fileId.jpg")
            ref.putFile(uri).await()
            val url = ref.downloadUrl.await().toString()
            Result.success(url)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun uploadMedicalAttachment(
        uri: Uri,
        fileName: String,
        title: String,
        reportType: String = "LAB_REPORT",
        bookingId: String = ""
    ): Result<MedicalReport> {
        var docPath = "medicalReports"
        return try {
            val uid = requireUserId()
            val safeFileName = fileName.replace(Regex("[^a-zA-Z0-9._\\-]"), "_")
                .ifBlank { "attachment_${System.currentTimeMillis()}" }
                .take(200)
            val safeTitle = title.trim().ifBlank { safeFileName }.take(160)
            val storageRef = storage.reference.child("medical_reports/$uid/${System.currentTimeMillis()}_$safeFileName")
            storageRef.putFile(uri).await()
            val downloadUrl = storageRef.downloadUrl.await().toString()

            val reportRef = db.collection("medicalReports").document()
            docPath = reportRef.path
            val payload = mapOf(
                "patientId" to uid,
                "uploadedByUid" to uid,
                "uploaderRole" to "PATIENT",
                "bookingId" to bookingId.take(128),
                "labBookingId" to "",
                "title" to safeTitle,
                "reportType" to if (reportType in listOf("PRESCRIPTION", "LAB_REPORT", "OTHER")) reportType else "OTHER",
                "fileUrl" to downloadUrl.take(1000),
                "fileName" to safeFileName,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            reportRef.set(payload).await()

            Result.success(
                MedicalReport(
                    id = reportRef.id,
                    patientId = uid,
                    uploadedByUid = uid,
                    uploaderRole = "PATIENT",
                    bookingId = bookingId,
                    title = safeTitle,
                    reportType = reportType,
                    fileUrl = downloadUrl,
                    fileName = safeFileName
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteMedicalReport(reportId: String): Result<Unit> {
        val docPath = "medicalReports/$reportId"
        return try {
            requireUserId()
            require(reportId.isNotBlank()) { "Report ID cannot be blank" }
            db.collection("medicalReports").document(reportId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    /**
     * Atomically locks the doctor's slot in /doctorAvailability/{slotKey} and creates the
     * /bookings/{bookingId} document in a single Firestore transaction so double-booking is
     * impossible. Bookings ALWAYS start in PENDING status with DEMO_PAID demo payment status.
     */
    suspend fun createAtomicBooking(
        patient: PatientProfile,
        doctor: DoctorProfile,
        consultationType: ConsultationType,
        appointmentDate: String,
        timeSlot: String,
        symptoms: String,
        medicalHistory: String,
        attachmentUrls: List<String>
    ): Result<String> {
        var path = "bookings"
        return try {
            val uid = requireUserId()
            val cleanSymptoms = symptoms.trim().take(1500)
            require(cleanSymptoms.isNotEmpty()) { "Please describe your symptoms before booking." }
            require(appointmentDate.isNotBlank()) { "Please select an appointment date." }
            require(timeSlot.isNotBlank()) { "Please select a time slot." }

            val doctorId = doctor.doctorId
            require(doctorId.isNotBlank()) { "Selected doctor is invalid." }

            val sanitizedDate = appointmentDate.replace(Regex("[^a-zA-Z0-9_-]"), "")
            val sanitizedSlot = timeSlot.replace(Regex("[^a-zA-Z0-9_-]"), "")
            val slotKey = "${doctorId}_${sanitizedDate}_${sanitizedSlot}".take(128)
            val bookingRef = db.collection("bookings").document()
            val bookingId = bookingRef.id
            path = bookingRef.path
            val slotRef = db.collection("doctorAvailability").document(slotKey)
            val notifRef = db.collection("notifications").document()

            val fee = if (consultationType == ConsultationType.ONLINE) {
                doctor.feeOnline
            } else {
                doctor.feePhysical
            }.coerceIn(0, 100000)

            db.runTransaction { tx ->
                val slotSnap = tx.get(slotRef)
                if (slotSnap.exists() && slotSnap.getBoolean("booked") == true) {
                    throw IllegalStateException("This slot has already been booked. Please pick another time.")
                }

                val bookingPayload = mapOf(
                    "patientId" to uid,
                    "doctorId" to doctorId,
                    "patientName" to patient.name.ifBlank { "HomeoCare Patient" }.take(100),
                    "patientAge" to patient.age.coerceIn(0, 120),
                    "patientGender" to patient.gender.take(20),
                    "patientPhone" to patient.phone.take(24),
                    "doctorName" to doctor.name.take(120),
                    "doctorPhotoUrl" to doctor.photoUrl.take(1000),
                    "doctorQualifications" to doctor.qualifications.take(160),
                    "doctorSpecialization" to doctor.specialization.take(160),
                    "consultationType" to consultationType.name,
                    "clinicName" to doctor.clinicName.ifBlank { "Homeopathy Clinic" }.take(160),
                    "clinicAddress" to doctor.clinicAddress.ifBlank { "Clinic Address" }.take(300),
                    "clinicLatitude" to doctor.clinicLatitude.coerceIn(-90.0, 90.0),
                    "clinicLongitude" to doctor.clinicLongitude.coerceIn(-180.0, 180.0),
                    "appointmentDate" to appointmentDate.take(40),
                    "timeSlot" to timeSlot.take(30),
                    "slotKey" to slotKey,
                    "symptoms" to cleanSymptoms,
                    "medicalHistory" to medicalHistory.trim().take(2000),
                    "attachmentUrls" to attachmentUrls.take(10),
                    "consultationFee" to fee,
                    "paymentStatus" to "DEMO_PAID",
                    "paymentMethod" to PaymentMethod.DEMO_SIMULATED.name,
                    "status" to BookingStatus.PENDING.name,
                    "videoChannelName" to "hc_room_$bookingId",
                    "rejectionReason" to "",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                tx.set(bookingRef, bookingPayload)

                if (slotSnap.exists()) {
                    tx.update(
                        slotRef,
                        mapOf(
                            "booked" to true,
                            "bookingId" to bookingId,
                            "lockedByUid" to uid,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                } else {
                    tx.set(
                        slotRef,
                        mapOf(
                            "doctorId" to doctorId,
                            "dateLabel" to appointmentDate.take(40),
                            "timeSlot" to timeSlot.take(30),
                            "booked" to true,
                            "bookingId" to bookingId,
                            "lockedByUid" to uid,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }

                tx.set(
                    notifRef,
                    mapOf(
                        "userId" to uid,
                        "senderUid" to uid,
                        "title" to "Booking Request Sent",
                        "message" to "Demo Payment – No Real Money Deducted. Awaiting ${doctor.name}'s confirmation for $appointmentDate ($timeSlot).",
                        "type" to "BOOKING_SUBMITTED",
                        "bookingId" to bookingId,
                        "read" to false,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                null
            }.await()

            Result.success(bookingId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun cancelBooking(booking: Booking): Result<Unit> {
        val path = "bookings/${booking.id}"
        return try {
            val uid = requireUserId()
            require(booking.id.isNotBlank()) { "Booking ID missing." }
            require(booking.parsedStatus in listOf(BookingStatus.PENDING, BookingStatus.ACCEPTED)) {
                "Only pending or accepted bookings can be cancelled."
            }

            val bookingRef = db.collection("bookings").document(booking.id)
            val slotRef = db.collection("doctorAvailability").document(booking.slotKey)
            val notifRef = db.collection("notifications").document()

            db.runTransaction { tx ->
                val bookingSnap = tx.get(bookingRef)
                if (!bookingSnap.exists()) throw IllegalStateException("Booking not found.")
                val slotSnap = if (booking.slotKey.isNotBlank()) tx.get(slotRef) else null

                tx.update(
                    bookingRef,
                    mapOf(
                        "status" to BookingStatus.CANCELLED.name,
                        "paymentStatus" to "REFUNDED",
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )

                if (slotSnap != null && slotSnap.exists() &&
                    slotSnap.getBoolean("booked") == true &&
                    slotSnap.getString("lockedByUid") == uid
                ) {
                    tx.update(
                        slotRef,
                        mapOf(
                            "booked" to false,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }

                tx.set(
                    notifRef,
                    mapOf(
                        "userId" to uid,
                        "senderUid" to uid,
                        "title" to "Appointment Cancelled",
                        "message" to "Your ${booking.appointmentDate} (${booking.timeSlot}) booking with ${booking.doctorName} was cancelled.",
                        "type" to "BOOKING_CANCELLED",
                        "bookingId" to booking.id,
                        "read" to false,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                null
            }.await()

            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun markNotificationRead(notificationId: String): Result<Unit> {
        val path = "notifications/$notificationId"
        return try {
            requireUserId()
            db.collection("notifications").document(notificationId)
                .update(
                    mapOf(
                        "read" to true,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteNotification(notificationId: String): Result<Unit> {
        val path = "notifications/$notificationId"
        return try {
            requireUserId()
            db.collection("notifications").document(notificationId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    /**
     * QA helper exclusively for built-in preset clinics until the separate Doctor App is launched.
     * Writes real Firestore booking status updates, notification records, and prescriptions.
     */
    suspend fun simulatePresetDoctorDecision(
        booking: Booking,
        accept: Boolean,
        rejectionReason: String = ""
    ): Result<Unit> {
        val path = "bookings/${booking.id}"
        return try {
            val uid = requireUserId()
            require(booking.doctorId in DoctorRepository.PRESET_DOCTOR_IDS) {
                "External doctor accounts must respond from the Doctor App."
            }
            require(booking.parsedStatus == BookingStatus.PENDING) {
                "Only pending bookings can be accepted or declined."
            }

            val bookingRef = db.collection("bookings").document(booking.id)
            val slotRef = db.collection("doctorAvailability").document(booking.slotKey)
            val notifRef = db.collection("notifications").document()

            val targetStatus = if (accept) BookingStatus.ACCEPTED else BookingStatus.REJECTED
            val cleanReason = if (accept) "" else rejectionReason.ifBlank { "Doctor unavailable for this slot" }

            db.runTransaction { tx ->
                val slotSnap = if (!accept && booking.slotKey.isNotBlank()) tx.get(slotRef) else null

                tx.update(
                    bookingRef,
                    mapOf(
                        "status" to targetStatus.name,
                        "rejectionReason" to cleanReason,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )

                if (!accept && slotSnap != null && slotSnap.exists()) {
                    tx.update(
                        slotRef,
                        mapOf(
                            "booked" to false,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }

                tx.set(
                    notifRef,
                    mapOf(
                        "userId" to uid,
                        "senderUid" to uid,
                        "title" to if (accept) "Appointment Accepted" else "Appointment Declined",
                        "message" to if (accept) {
                            "${booking.doctorName} accepted your ${booking.parsedType.label} booking for ${booking.appointmentDate} at ${booking.timeSlot}."
                        } else {
                            "${booking.doctorName} declined your request: $cleanReason"
                        },
                        "type" to if (accept) {
                            if (booking.parsedType == ConsultationType.ONLINE) "VIDEO_READY" else "BOOKING_ACCEPTED"
                        } else "BOOKING_REJECTED",
                        "bookingId" to booking.id,
                        "read" to false,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                null
            }.await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun simulatePresetDoctorComplete(booking: Booking): Result<Unit> {
        val path = "bookings/${booking.id}"
        return try {
            val uid = requireUserId()
            require(booking.doctorId in DoctorRepository.PRESET_DOCTOR_IDS) {
                "External doctor accounts complete consultations from the Doctor App."
            }
            require(booking.parsedStatus == BookingStatus.ACCEPTED) {
                "Booking must be accepted first."
            }

            val bookingRef = db.collection("bookings").document(booking.id)
            val rxRef = db.collection("prescriptions").document()
            val notifRef = db.collection("notifications").document()

            db.runBatch { batch ->
                batch.update(
                    bookingRef,
                    mapOf(
                        "status" to BookingStatus.COMPLETED.name,
                        "rejectionReason" to "",
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                batch.set(
                    rxRef,
                    mapOf(
                        "patientId" to uid,
                        "doctorId" to booking.doctorId,
                        "bookingId" to booking.id,
                        "doctorName" to booking.doctorName,
                        "title" to "Constitutional Homeopathy Plan",
                        "remedies" to "Arsenicum Album 30C, Pulsatilla 200C",
                        "dosage" to "4 globules twice daily 30 min before meals",
                        "notes" to "Avoid coffee and mint 20 minutes around dosage. Drink warm water.",
                        "fileUrl" to "",
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                batch.set(
                    notifRef,
                    mapOf(
                        "userId" to uid,
                        "senderUid" to uid,
                        "title" to "Consultation Completed & Rx Added",
                        "message" to "${booking.doctorName} completed your consultation and shared a prescription.",
                        "type" to "PRESCRIPTION_READY",
                        "bookingId" to booking.id,
                        "read" to false,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }.await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }
}

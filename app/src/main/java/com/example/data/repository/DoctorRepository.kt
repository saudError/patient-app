package com.example.data.repository

import android.content.Context
import com.example.R
import com.example.data.firebase.OperationType
import com.example.data.firebase.handleFirestoreError
import com.example.data.model.DoctorAvailabilitySlot
import com.example.data.model.DoctorProfile
import com.example.data.model.DoctorReview
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

/**
 * Read-only access to registered homeopathy doctors, their PERMANENT STATIC clinic coordinates,
 * reviews, and real-time slot availability. Patients NEVER write/overwrite doctor clinic documents.
 */
class DoctorRepository(
    private val db: FirebaseFirestore
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private val auth = Firebase.auth

    fun observeDoctors(): Flow<List<DoctorProfile>> = flow {
        val uid = auth.currentUser?.uid
        if (uid.isNullOrBlank()) {
            emit(emptyList())
            return@flow
        }
        val path = "doctors"
        emitAll(
            db.collection(path)
                .snapshots()
                .map { snapshot ->
                    snapshot.documents.mapNotNull { doc -> doc.toDoctorProfileSafe() }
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

    fun observeDoctor(doctorId: String): Flow<DoctorProfile?> = flow {
        val uid = auth.currentUser?.uid
        if (uid.isNullOrBlank() || doctorId.isBlank()) {
            emit(null)
            return@flow
        }
        val path = "doctors/$doctorId"
        emitAll(
            db.collection("doctors").document(doctorId)
                .snapshots()
                .map { snapshot ->
                    if (!snapshot.exists()) null
                    else snapshot.toDoctorProfileSafe()
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    fun observeDoctorReviews(doctorId: String): Flow<List<DoctorReview>> = flow {
        val uid = auth.currentUser?.uid
        if (uid.isNullOrBlank() || doctorId.isBlank()) {
            emit(emptyList())
            return@flow
        }
        val path = "doctors/$doctorId/reviews"
        emitAll(
            db.collection("doctors").document(doctorId).collection("reviews")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        DoctorReview::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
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

    fun observeDoctorBookedSlots(doctorId: String, dateLabel: String): Flow<List<DoctorAvailabilitySlot>> = flow {
        val uid = auth.currentUser?.uid
        if (uid.isNullOrBlank() || doctorId.isBlank() || dateLabel.isBlank()) {
            emit(emptyList())
            return@flow
        }
        val path = "doctorAvailability"
        emitAll(
            db.collection(path)
                .whereEqualTo("doctorId", doctorId)
                .snapshots()
                .map { snapshot ->
                    snapshot.documents.mapNotNull { doc ->
                        val data = doc.getData(DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) ?: return@mapNotNull null
                        val slotDateLabel = (data["dateLabel"] as? String)?.trim().orEmpty()
                        val partnerDate = (data["date"] as? String)?.trim().orEmpty()
                        val resolvedDate = slotDateLabel.ifBlank { partnerDate }
                        if (resolvedDate != dateLabel) return@mapNotNull null
                        DoctorAvailabilitySlot(
                            id = doc.id,
                            doctorId = (data["doctorId"] as? String).orEmpty().ifBlank { doctorId },
                            dateLabel = resolvedDate,
                            timeSlot = (data["timeSlot"] as? String).orEmpty(),
                            booked = data["booked"] as? Boolean ?: false,
                            bookingId = (data["bookingId"] as? String).orEmpty(),
                            lockedByUid = (data["lockedByUid"] as? String).orEmpty(),
                            updatedAt = data["updatedAt"] as? com.google.firebase.Timestamp
                        )
                    }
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

    suspend fun submitDoctorReview(
        doctorId: String,
        patientName: String,
        rating: Double,
        comment: String
    ): Result<Unit> {
        var path = "doctors/$doctorId/reviews"
        return try {
            val uid = auth.currentUser?.uid
                ?: throw IllegalStateException("Please sign in to submit a review.")
            require(doctorId.isNotBlank()) { "Doctor ID is required." }
            val cleanComment = comment.trim().take(600)
            require(cleanComment.isNotEmpty()) { "Please enter your review comment." }
            val boundedRating = rating.coerceIn(1.0, 5.0)
            val reviewRef = db.collection("doctors").document(doctorId).collection("reviews").document()
            path = reviewRef.path

            val payload = mapOf(
                "doctorId" to doctorId,
                "patientId" to uid,
                "patientName" to patientName.trim().ifBlank { "HomeoCare Patient" }.take(100),
                "rating" to boundedRating,
                "comment" to cleanComment,
                "createdAt" to FieldValue.serverTimestamp()
            )
            reviewRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun ensureDefaultClinicsSeeded(): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.success(Unit)
        var currentPath = "doctors"
        return try {
            val existing = db.collection("doctors").limit(1).get().await()
            if (!existing.isEmpty) return Result.success(Unit)

            val defaultDoctors = listOf(
                mapOf(
                    "userId" to "dr_ananya_mehta",
                    "name" to "Dr. Ananya Mehta",
                    "qualifications" to "BHMS, MD (Hom.)",
                    "specialization" to "Skin, Hair & Chronic Allergies",
                    "shortTags" to "Skin · Hair",
                    "experienceYears" to 12,
                    "regNumber" to "CCH-44129",
                    "about" to "Classical homeopathy specialist focusing on chronic eczema, psoriasis, hair thinning, and respiratory allergies.",
                    "photoUrl" to "",
                    "clinicName" to "Mehta Classical Homeo Clinic",
                    "clinicAddress" to "Shop 14, Indiranagar 100ft Rd, Bengaluru 560038",
                    "cityArea" to "Bengaluru",
                    "clinicLatitude" to 12.9784,
                    "clinicLongitude" to 77.6408,
                    "feePhysical" to 600,
                    "feeOnline" to 450,
                    "rating" to 4.9,
                    "reviewCount" to 42,
                    "verified" to true,
                    "availableToday" to true,
                    "supportsPhysical" to true,
                    "supportsOnline" to true,
                    "specializations" to listOf("Skin & Eczema", "Hair & Scalp", "Allergies", "Immunity"),
                    "availableSlots" to listOf("09:30 AM", "11:00 AM", "01:00 PM", "04:00 PM", "06:00 PM"),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ),
                mapOf(
                    "userId" to "dr_rajesh_sharma",
                    "name" to "Dr. Rajesh Sharma",
                    "qualifications" to "BHMS, FCHD (Mumbai)",
                    "specialization" to "Respiratory, Sinusitis & Immunity",
                    "shortTags" to "Respiratory · Immunity",
                    "experienceYears" to 15,
                    "regNumber" to "MAH-29841",
                    "about" to "Constitutional homeopathy care for asthma, allergic rhinitis, pediatric immunity, and recurrent tonsillitis.",
                    "photoUrl" to "",
                    "clinicName" to "Prana Holistic Homeo Center",
                    "clinicAddress" to "Suite 204, Link Road, Andheri West, Mumbai 400053",
                    "cityArea" to "Mumbai",
                    "clinicLatitude" to 19.1364,
                    "clinicLongitude" to 72.8296,
                    "feePhysical" to 700,
                    "feeOnline" to 500,
                    "rating" to 4.8,
                    "reviewCount" to 68,
                    "verified" to true,
                    "availableToday" to true,
                    "supportsPhysical" to true,
                    "supportsOnline" to true,
                    "specializations" to listOf("Respiratory", "Immunity", "Asthma", "Allergies"),
                    "availableSlots" to listOf("10:00 AM", "12:00 PM", "03:30 PM", "05:30 PM"),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ),
                mapOf(
                    "userId" to "dr_priya_nair",
                    "name" to "Dr. Priya Nair",
                    "qualifications" to "BHMS, MSc (Clinical Homeopathy)",
                    "specialization" to "Digestive, Gut Health & Thyroid",
                    "shortTags" to "Digestive · Wellness",
                    "experienceYears" to 9,
                    "regNumber" to "DEL-51092",
                    "about" to "Gentle constitutional remedies for chronic acidity, IBS, migraine, and hormonal wellness.",
                    "photoUrl" to "",
                    "clinicName" to "Arogya Homeo Wellness Clinic",
                    "clinicAddress" to "B-12, Hauz Khas Enclave, New Delhi 110016",
                    "cityArea" to "New Delhi",
                    "clinicLatitude" to 28.5494,
                    "clinicLongitude" to 77.2001,
                    "feePhysical" to 550,
                    "feeOnline" to 400,
                    "rating" to 4.9,
                    "reviewCount" to 31,
                    "verified" to true,
                    "availableToday" to true,
                    "supportsPhysical" to true,
                    "supportsOnline" to true,
                    "specializations" to listOf("Digestive", "Migraine", "Stress & Sleep"),
                    "availableSlots" to listOf("09:00 AM", "11:30 AM", "04:30 PM", "07:00 PM"),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ),
                mapOf(
                    "userId" to "dr_vikram_desai",
                    "name" to "Dr. Vikram Desai",
                    "qualifications" to "BHMS, MD (Organon of Medicine)",
                    "specialization" to "Stress, Migraine & Joint Pain",
                    "shortTags" to "Migraine · Joints",
                    "experienceYears" to 18,
                    "regNumber" to "TS-18403",
                    "about" to "Senior homeopathic physician specializing in chronic migraine, insomnia, stress recovery, and joint stiffness.",
                    "photoUrl" to "",
                    "clinicName" to "Desai Homeopathic Polyclinic",
                    "clinicAddress" to "Road No. 12, Banjara Hills, Hyderabad 500034",
                    "cityArea" to "Hyderabad",
                    "clinicLatitude" to 17.4126,
                    "clinicLongitude" to 78.4398,
                    "feePhysical" to 650,
                    "feeOnline" to 450,
                    "rating" to 4.7,
                    "reviewCount" to 54,
                    "verified" to true,
                    "availableToday" to true,
                    "supportsPhysical" to true,
                    "supportsOnline" to true,
                    "specializations" to listOf("Stress & Sleep", "Migraine", "Immunity", "Hair & Scalp"),
                    "availableSlots" to listOf("10:30 AM", "01:30 PM", "05:00 PM", "06:30 PM"),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )

            defaultDoctors.forEach { payload ->
                val docId = payload["userId"] as String
                currentPath = "doctors/$docId"
                val ref = db.collection("doctors").document(docId)
                if (!ref.get().await().exists()) {
                    ref.set(payload).await()
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (auth.currentUser?.uid == uid) {
                handleFirestoreError(e, OperationType.CREATE, currentPath)
            }
            Result.failure(e)
        }
    }

    private fun DocumentSnapshot.toDoctorProfileSafe(): DoctorProfile? {
        val data = getData(DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) ?: return null
        return mapDoctorProfile(id, data)
    }

    companion object {
        val DEFAULT_SLOTS = listOf("09:30 AM", "11:00 AM", "01:00 PM", "04:00 PM", "06:00 PM")

        val PRESET_DOCTOR_IDS = setOf(
            "dr_ananya_mehta",
            "dr_rajesh_sharma",
            "dr_priya_nair",
            "dr_vikram_desai"
        )

        fun mapDoctorProfile(docId: String, data: Map<String, Any?>): DoctorProfile? {
            return runCatching {
                fun safeStr(key: String, default: String = ""): String = when (val v = data[key]) {
                    is String -> v.trim().ifBlank { default }
                    is List<*> -> v.mapNotNull { it?.toString()?.trim()?.takeIf(String::isNotEmpty) }
                        .joinToString(" · ")
                        .ifBlank { default }
                    else -> default
                }

                val rawName = safeStr("name")
                if (rawName.isBlank()) return null

                fun numInt(key: String, default: Int = 0): Int = when (val v = data[key]) {
                    is Number -> v.toInt()
                    is String -> v.trim().toIntOrNull() ?: default
                    else -> default
                }

                fun numDouble(key: String, default: Double = 0.0): Double = when (val v = data[key]) {
                    is Number -> v.toDouble()
                    is String -> v.trim().toDoubleOrNull() ?: default
                    else -> default
                }

                fun safeBool(key: String, default: Boolean): Boolean = when (val v = data[key]) {
                    is Boolean -> v
                    is String -> v.trim().equals("true", ignoreCase = true)
                    else -> default
                }

                fun stringList(key: String): List<String> = when (val v = data[key]) {
                    is List<*> -> v.mapNotNull { it?.toString()?.trim()?.takeIf(String::isNotEmpty) }
                    is String -> v.split(",", "·").map { it.trim() }.filter { it.isNotEmpty() }
                    else -> emptyList()
                }

                fun safeTimestamp(key: String): com.google.firebase.Timestamp? = when (val v = data[key]) {
                    is com.google.firebase.Timestamp -> v
                    is Number -> com.google.firebase.Timestamp(v.toLong() / 1000L, 0)
                    else -> null
                }

                val specializations = stringList("specializations")
                val parsedShortTags = safeStr("shortTags").ifBlank {
                    specializations.take(2).joinToString(" · ")
                }
                val slots = stringList("availableSlots").ifEmpty { DEFAULT_SLOTS }
                val baseFee = numInt("fee", -1)
                val physicalFee = if (data["feePhysical"] != null) numInt("feePhysical", 500) else if (baseFee >= 0) baseFee else 500
                val onlineFee = if (data["feeOnline"] != null) numInt("feeOnline", 400) else if (baseFee >= 0) baseFee else 400

                DoctorProfile(
                    id = docId,
                    userId = safeStr("userId", docId),
                    name = rawName,
                    qualifications = safeStr("qualifications", "BHMS"),
                    specialization = safeStr("specialization", "Homeopathy Consultation"),
                    shortTags = parsedShortTags,
                    experienceYears = numInt("experienceYears", 0),
                    regNumber = safeStr("regNumber"),
                    about = safeStr("about"),
                    photoUrl = safeStr("photoUrl"),
                    clinicName = safeStr("clinicName", "Homeopathy Clinic"),
                    clinicAddress = safeStr("clinicAddress"),
                    cityArea = safeStr("cityArea"),
                    clinicLatitude = numDouble("clinicLatitude", 0.0),
                    clinicLongitude = numDouble("clinicLongitude", 0.0),
                    feePhysical = physicalFee,
                    feeOnline = onlineFee,
                    rating = numDouble("rating", 4.5),
                    reviewCount = numInt("reviewCount", 0),
                    verified = safeBool("verified", false),
                    availableToday = safeBool("availableToday", true),
                    supportsPhysical = safeBool("supportsPhysical", true),
                    supportsOnline = safeBool("supportsOnline", true),
                    specializations = specializations,
                    availableSlots = slots,
                    createdAt = safeTimestamp("createdAt"),
                    updatedAt = safeTimestamp("updatedAt")
                )
            }.getOrNull()
        }
    }
}

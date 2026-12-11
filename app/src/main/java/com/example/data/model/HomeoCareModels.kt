package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

enum class ConsultationType(val label: String) {
    ONLINE("Online Video"),
    PHYSICAL("Clinic Visit");

    companion object {
        fun fromRaw(raw: String?): ConsultationType =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: PHYSICAL
    }
}

enum class BookingStatus(val label: String) {
    PENDING("Pending Approval"),
    ACCEPTED("Accepted"),
    REJECTED("Declined"),
    CANCELLED("Cancelled"),
    COMPLETED("Completed");

    companion object {
        fun fromRaw(raw: String?): BookingStatus =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: PENDING
    }
}

enum class PaymentStatus(val label: String) {
    DEMO_PAID("Demo Paid"),
    REFUNDED("Demo Refunded"),
    UNPAID("Unpaid");

    companion object {
        fun fromRaw(raw: String?): PaymentStatus =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: UNPAID
    }
}

/**
 * Designed for seamless future integration with Razorpay / UPI SDKs while remaining strictly DEMO ONLY now.
 */
enum class PaymentMethod(val label: String) {
    DEMO_SIMULATED("Demo Payment (No Real Money)"),
    RAZORPAY_FUTURE("Razorpay (Future Ready)"),
    UPI_FUTURE("UPI (Future Ready)")
}

enum class DistanceFilter(val label: String, val maxKm: Double?) {
    KM_5("5 km", 5.0),
    KM_10("10 km", 10.0),
    KM_25("25 km", 25.0),
    KM_50("50 km", 50.0),
    ALL("All", null)
}

enum class DashboardBookingFilter(val label: String) {
    UPCOMING("Upcoming"),
    PENDING("Pending"),
    ACCEPTED("Accepted"),
    PAST("Past"),
    CANCELLED("Cancelled")
}

@Keep
@IgnoreExtraProperties
data class UserAccount(
    @DocumentId val id: String = "",
    val userId: String = "",
    val role: String = "PATIENT",
    val name: String = "",
    val email: String = "",
    val phone: String = "",
    val photoUrl: String = "",
    val fcmToken: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class PatientProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val age: Int = 0,
    val gender: String = "",
    val phone: String = "",
    val email: String = "",
    val photoUrl: String = "",
    val cityArea: String = "",
    val currentLatitude: Double? = null,
    val currentLongitude: Double? = null,
    val medicalHistory: String = "",
    val fcmToken: String = "",
    @ServerTimestamp val locationUpdatedAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class DoctorProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val qualifications: String = "",
    val specialization: String = "",
    val shortTags: String = "",
    val experienceYears: Int = 0,
    val regNumber: String = "",
    val about: String = "",
    val photoUrl: String = "",
    val clinicName: String = "",
    val clinicAddress: String = "",
    val cityArea: String = "",
    val clinicLatitude: Double = 0.0,
    val clinicLongitude: Double = 0.0,
    val feePhysical: Int = 0,
    val feeOnline: Int = 0,
    val rating: Double = 0.0,
    val reviewCount: Int = 0,
    val verified: Boolean = false,
    val availableToday: Boolean = true,
    val supportsPhysical: Boolean = true,
    val supportsOnline: Boolean = true,
    val specializations: List<String> = emptyList(),
    val availableSlots: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val doctorId: String get() = id.ifBlank { userId }
}

@Keep
@IgnoreExtraProperties
data class DoctorReview(
    @DocumentId val id: String = "",
    val doctorId: String = "",
    val patientId: String = "",
    val patientName: String = "",
    val rating: Double = 5.0,
    val comment: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class DoctorAvailabilitySlot(
    @DocumentId val id: String = "",
    val doctorId: String = "",
    val dateLabel: String = "",
    val timeSlot: String = "",
    val booked: Boolean = false,
    val bookingId: String = "",
    val lockedByUid: String = "",
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class Booking(
    @DocumentId val id: String = "",
    val patientId: String = "",
    val doctorId: String = "",
    val patientName: String = "",
    val patientAge: Int = 0,
    val patientGender: String = "",
    val patientPhone: String = "",
    val doctorName: String = "",
    val doctorPhotoUrl: String = "",
    val doctorQualifications: String = "",
    val doctorSpecialization: String = "",
    val consultationType: String = "PHYSICAL",
    val clinicName: String = "",
    val clinicAddress: String = "",
    val clinicLatitude: Double = 0.0,
    val clinicLongitude: Double = 0.0,
    val appointmentDate: String = "",
    val timeSlot: String = "",
    val slotKey: String = "",
    val symptoms: String = "",
    val medicalHistory: String = "",
    val attachmentUrls: List<String> = emptyList(),
    val consultationFee: Int = 0,
    val paymentStatus: String = "DEMO_PAID",
    val paymentMethod: String = "DEMO_SIMULATED",
    val status: String = "PENDING",
    val videoChannelName: String = "",
    val rejectionReason: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val parsedType: ConsultationType get() = ConsultationType.fromRaw(consultationType)
    val parsedStatus: BookingStatus get() = BookingStatus.fromRaw(status)
    val parsedPaymentStatus: PaymentStatus get() = PaymentStatus.fromRaw(paymentStatus)
    val canJoinVideoCall: Boolean
        get() = parsedType == ConsultationType.ONLINE && parsedStatus == BookingStatus.ACCEPTED
}

@Keep
@IgnoreExtraProperties
data class Prescription(
    @DocumentId val id: String = "",
    val patientId: String = "",
    val doctorId: String = "",
    val bookingId: String = "",
    val doctorName: String = "",
    val title: String = "",
    val remedies: String = "",
    val dosage: String = "",
    val notes: String = "",
    val fileUrl: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class MedicalReport(
    @DocumentId val id: String = "",
    val patientId: String = "",
    val uploadedByUid: String = "",
    val uploaderRole: String = "PATIENT",
    val bookingId: String = "",
    val labBookingId: String = "",
    val title: String = "",
    val reportType: String = "LAB_REPORT",
    val fileUrl: String = "",
    val fileName: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class NotificationItem(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val message: String = "",
    val type: String = "BOOKING_SUBMITTED",
    val bookingId: String = "",
    val read: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

data class HomeopathyCategory(
    val id: String,
    val title: String,
    val subtitle: String,
    val queryKeyword: String
)

object HomeopathyCategories {
    val items = listOf(
        HomeopathyCategory("skin", "Skin & Eczema", "Allergies, psoriasis, acne", "Skin"),
        HomeopathyCategory("hair", "Hair & Scalp", "Alopecia, dandruff, thinning", "Hair"),
        HomeopathyCategory("resp", "Respiratory", "Asthma, sinusitis, cough", "Respiratory"),
        HomeopathyCategory("immunity", "Immunity", "Recurring colds & fatigue", "Immunity"),
        HomeopathyCategory("digestive", "Digestive", "Acidity, IBS, gut balance", "Digestive"),
        HomeopathyCategory("mind", "Stress & Sleep", "Migraine, anxiety, insomnia", "Migraine")
    )
}

data class DoctorWithDistance(
    val doctor: DoctorProfile,
    val distanceKm: Double?
)

data class BookingDraft(
    val doctorId: String = "",
    val consultationType: ConsultationType = ConsultationType.ONLINE,
    val appointmentDate: String = "",
    val timeSlot: String = "",
    val symptoms: String = "",
    val medicalHistory: String = "",
    val uploadedAttachmentUrls: List<String> = emptyList(),
    val uploadedAttachmentNames: List<String> = emptyList()
)

data class AgoraCallCredentials(
    val token: String,
    val appId: String,
    val channelName: String,
    val uid: Int,
    val expiresAt: Long
)

sealed interface AgoraCallState {
    data object Idle : AgoraCallState
    data object FetchingToken : AgoraCallState
    data class NeedsConfig(
        val message: String,
        val channelName: String,
        val hasAppId: Boolean
    ) : AgoraCallState
    data object Connecting : AgoraCallState
    data class WaitingForDoctor(
        val channelName: String = "",
        val localUid: Int = 0
    ) : AgoraCallState
    data class Connected(
        val remoteUid: Int,
        val channelName: String = "",
        val localUid: Int = 0,
        val remoteVideoMuted: Boolean = false
    ) : AgoraCallState
    data object Reconnecting : AgoraCallState
    data class Ended(val reason: String = "Consultation ended") : AgoraCallState
    data class Failed(val message: String) : AgoraCallState
}

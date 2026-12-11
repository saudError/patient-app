package com.example.ui

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.view.SurfaceView
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.R
import com.example.data.firebase.friendlyFirestoreMessage
import com.example.data.local.AgoraPreferences
import com.example.data.local.AgoraSavedConfig
import com.example.data.model.AgoraCallState
import com.example.data.model.Booking
import com.example.data.model.BookingDraft
import com.example.data.model.BookingStatus
import com.example.data.model.ConsultationType
import com.example.data.model.DashboardBookingFilter
import com.example.data.model.DistanceFilter
import com.example.data.model.DoctorAvailabilitySlot
import com.example.data.model.DoctorProfile
import com.example.data.model.DoctorReview
import com.example.data.model.DoctorWithDistance
import com.example.data.model.MedicalReport
import com.example.data.model.NotificationItem
import com.example.data.model.PatientProfile
import com.example.data.model.Prescription
import com.example.data.model.UiState
import com.example.data.repository.DoctorRepository
import com.example.data.repository.PatientAuthRepository
import com.example.data.repository.PatientBookingRepository
import com.example.data.repository.VideoCallRepository
import com.example.location.Coordinates
import com.example.location.LocationUtils
import com.example.location.PatientLocationTracker
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

data class DiscoveryFilters(
    val query: String = "",
    val selectedCategory: String = "All",
    val consultationMode: ConsultationType = ConsultationType.PHYSICAL,
    val distanceFilter: DistanceFilter = DistanceFilter.ALL,
    val manualCityFallback: String = ""
)

data class BookingUiStatus(
    val isSubmitting: Boolean = false,
    val isUploadingAttachment: Boolean = false,
    val errorMessage: String? = null,
    val completedBookingId: String? = null
)

@OptIn(ExperimentalCoroutinesApi::class)
class HomeoCareViewModel(
    val currentUserId: String,
    private val appContext: Context,
    private val authRepository: PatientAuthRepository,
    private val doctorRepository: DoctorRepository,
    private val bookingRepository: PatientBookingRepository,
    private val videoCallRepository: VideoCallRepository,
    private val agoraPreferences: AgoraPreferences,
    private val locationTracker: PatientLocationTracker
) : ViewModel() {

    private fun <T> Flow<T>.asUiStateStream(fallbackError: String): StateFlow<UiState<T>> =
        this.map<T, UiState<T>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                emit(UiState.Error(friendlyFirestoreMessage(firestoreError ?: error, fallbackError)))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000L),
                initialValue = UiState.Loading
            )

    val patientProfileState: StateFlow<UiState<PatientProfile?>> =
        authRepository.observePatientProfile(currentUserId)
            .asUiStateStream("Unable to load your profile.")

    val doctorsState: StateFlow<UiState<List<DoctorProfile>>> =
        doctorRepository.observeDoctors()
            .asUiStateStream("Unable to load registered homeopathy doctors.")

    val bookingsState: StateFlow<UiState<List<Booking>>> =
        bookingRepository.observePatientBookings(currentUserId)
            .asUiStateStream("Unable to load your appointments.")

    val prescriptionsState: StateFlow<UiState<List<Prescription>>> =
        bookingRepository.observePrescriptions(currentUserId)
            .asUiStateStream("Unable to load prescriptions.")

    val medicalReportsState: StateFlow<UiState<List<MedicalReport>>> =
        bookingRepository.observeMedicalReports(currentUserId)
            .asUiStateStream("Unable to load medical reports.")

    val notificationsState: StateFlow<UiState<List<NotificationItem>>> =
        bookingRepository.observeNotifications(currentUserId)
            .asUiStateStream("Unable to load notifications.")

    val unreadNotificationCount: StateFlow<Int> = notificationsState
        .map { state ->
            when (state) {
                is UiState.Success -> state.data.count { !it.read }
                else -> 0
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), 0)

    private val _liveCoordinates = MutableStateFlow<Coordinates?>(null)
    val liveCoordinates: StateFlow<Coordinates?> = _liveCoordinates.asStateFlow()

    private val _locationPermissionGranted = MutableStateFlow(LocationUtils.hasLocationPermission(appContext))
    val locationPermissionGranted: StateFlow<Boolean> = _locationPermissionGranted.asStateFlow()

    private val _discoveryFilters = MutableStateFlow(DiscoveryFilters())
    val discoveryFilters: StateFlow<DiscoveryFilters> = _discoveryFilters.asStateFlow()

    private val _selectedDoctorId = MutableStateFlow("")
    private val _selectedSlotDate = MutableStateFlow(upcomingDateLabels().first())

    val selectedDoctorState: StateFlow<UiState<DoctorProfile?>> = _selectedDoctorId
        .flatMapLatest { id ->
            if (id.isBlank()) flowOf(null) else doctorRepository.observeDoctor(id)
        }
        .asUiStateStream("Unable to load doctor profile.")

    val selectedDoctorReviewsState: StateFlow<UiState<List<DoctorReview>>> = _selectedDoctorId
        .flatMapLatest { id ->
            if (id.isBlank()) flowOf(emptyList()) else doctorRepository.observeDoctorReviews(id)
        }
        .asUiStateStream("Unable to load reviews.")

    val selectedDoctorBookedSlots: StateFlow<List<DoctorAvailabilitySlot>> = combine(
        _selectedDoctorId,
        _selectedSlotDate
    ) { docId, dateLabel -> docId to dateLabel }
        .flatMapLatest { (docId, dateLabel) ->
            if (docId.isBlank() || dateLabel.isBlank()) flowOf(emptyList())
            else doctorRepository.observeDoctorBookedSlots(docId, dateLabel)
                .catch { emit(emptyList()) }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    private val _bookingDraft = MutableStateFlow(
        BookingDraft(appointmentDate = upcomingDateLabels().first())
    )
    val bookingDraft: StateFlow<BookingDraft> = _bookingDraft.asStateFlow()

    private val _bookingStatus = MutableStateFlow(BookingUiStatus())
    val bookingStatus: StateFlow<BookingUiStatus> = _bookingStatus.asStateFlow()

    private val _dashboardFilter = MutableStateFlow(DashboardBookingFilter.UPCOMING)
    val dashboardFilter: StateFlow<DashboardBookingFilter> = _dashboardFilter.asStateFlow()

    private val _selectedBookingId = MutableStateFlow<String?>(null)
    val selectedBookingId: StateFlow<String?> = _selectedBookingId.asStateFlow()

    private val _actionMessage = MutableStateFlow<String?>(null)
    val actionMessage: StateFlow<String?> = _actionMessage.asStateFlow()

    val agoraCallState: StateFlow<AgoraCallState> = videoCallRepository.callState
    val micMuted: StateFlow<Boolean> = videoCallRepository.micMuted
    val cameraEnabled: StateFlow<Boolean> = videoCallRepository.cameraEnabled
    val speakerEnabled: StateFlow<Boolean> = videoCallRepository.speakerEnabled

    /**
     * Combines doctors list with patient's live GPS coordinates (or saved profile coordinates)
     * to compute dynamic Haversine distance to each doctor's PERMANENT STATIC clinic coordinates.
     */
    val doctorsWithDistance: StateFlow<UiState<List<DoctorWithDistance>>> = combine(
        doctorsState,
        patientProfileState,
        _liveCoordinates
    ) { docUiState, profileUiState, gpsCoords ->
        val profile = (profileUiState as? UiState.Success)?.data
        val patientCoords = gpsCoords ?: run {
            val lat = profile?.currentLatitude
            val lng = profile?.currentLongitude
            if (lat != null && lng != null) Coordinates(lat, lng) else null
        }

        when (docUiState) {
            is UiState.Loading -> UiState.Loading
            is UiState.Error -> docUiState
            is UiState.Success -> {
                val mapped = docUiState.data.map { doctor ->
                    val dist = if (patientCoords != null &&
                        (doctor.clinicLatitude != 0.0 || doctor.clinicLongitude != 0.0)
                    ) {
                        LocationUtils.distanceKm(
                            patientCoords.latitude,
                            patientCoords.longitude,
                            doctor.clinicLatitude,
                            doctor.clinicLongitude
                        )
                    } else {
                        null
                    }
                    DoctorWithDistance(doctor = doctor, distanceKm = dist)
                }
                UiState.Success(mapped)
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    /**
     * Enforces Nearby Doctor Rules:
     * - PHYSICAL mode: filters by distance (5 km, 10 km, 25 km, 50 km, All) when GPS is available,
     *   or by manual city fallback when location permission is denied.
     * - ONLINE mode: shows doctors from ANYWHERE without any distance restrictions.
     */
    val filteredDoctorsState: StateFlow<UiState<List<DoctorWithDistance>>> = combine(
        doctorsWithDistance,
        _discoveryFilters
    ) { doctorsUi, filters ->
        when (doctorsUi) {
            is UiState.Loading -> UiState.Loading
            is UiState.Error -> doctorsUi
            is UiState.Success -> {
                val q = filters.query.trim()
                val cityFallback = filters.manualCityFallback.trim()

                val filtered = doctorsUi.data.filter { item ->
                    val doc = item.doctor
                    val supportsMode = if (filters.consultationMode == ConsultationType.ONLINE) {
                        doc.supportsOnline
                    } else {
                        doc.supportsPhysical
                    }

                    val matchesQuery = q.isEmpty() ||
                        doc.name.contains(q, ignoreCase = true) ||
                        doc.specialization.contains(q, ignoreCase = true) ||
                        doc.clinicName.contains(q, ignoreCase = true) ||
                        doc.clinicAddress.contains(q, ignoreCase = true) ||
                        doc.cityArea.contains(q, ignoreCase = true) ||
                        doc.specializations.any { it.contains(q, ignoreCase = true) }

                    val matchesCategory = filters.selectedCategory == "All" ||
                        doc.specialization.contains(filters.selectedCategory, ignoreCase = true) ||
                        doc.shortTags.contains(filters.selectedCategory, ignoreCase = true) ||
                        doc.specializations.any {
                            it.contains(filters.selectedCategory, ignoreCase = true)
                        }

                    val matchesLocationOrDistance = if (filters.consultationMode == ConsultationType.ONLINE) {
                        true // Online consultations ignore distance restrictions
                    } else {
                        val maxKm = filters.distanceFilter.maxKm
                        val passesKm = when {
                            maxKm == null -> true
                            item.distanceKm == null -> true
                            else -> item.distanceKm <= maxKm
                        }
                        val passesManualCity = cityFallback.isEmpty() ||
                            doc.cityArea.contains(cityFallback, ignoreCase = true) ||
                            doc.clinicAddress.contains(cityFallback, ignoreCase = true)
                        passesKm && passesManualCity
                    }

                    supportsMode && matchesQuery && matchesCategory && matchesLocationOrDistance
                }.let { list ->
                    if (filters.consultationMode == ConsultationType.PHYSICAL) {
                        list.sortedBy { it.distanceKm ?: Double.MAX_VALUE }
                    } else {
                        list.sortedByDescending { it.doctor.rating }
                    }
                }
                UiState.Success(filtered)
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val agoraConfig: StateFlow<AgoraSavedConfig> = agoraPreferences.configFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), AgoraSavedConfig())

    init {
        viewModelScope.launch {
            doctorRepository.ensureDefaultClinicsSeeded()
        }
        viewModelScope.launch {
            authRepository.syncFcmToken()
        }
        if (LocationUtils.hasLocationPermission(appContext)) {
            startLocationUpdates()
        }
    }

    fun onLocationPermissionResult(granted: Boolean) {
        _locationPermissionGranted.value = granted
        if (granted) {
            startLocationUpdates()
        }
    }

    fun refreshPatientLocation() {
        viewModelScope.launch {
            if (!LocationUtils.hasLocationPermission(appContext)) {
                _locationPermissionGranted.value = false
                return@launch
            }
            _locationPermissionGranted.value = true
            val coords = locationTracker.getCurrentCoordinates()
            if (coords != null) {
                _liveCoordinates.value = coords
                authRepository.updatePatientDynamicLocation(coords.latitude, coords.longitude)
            }
        }
    }

    private fun startLocationUpdates() {
        viewModelScope.launch {
            val initial = locationTracker.getCurrentCoordinates()
            if (initial != null) {
                _liveCoordinates.value = initial
                authRepository.updatePatientDynamicLocation(initial.latitude, initial.longitude)
            }
            locationTracker.observeLocationUpdates().collect { coords ->
                _liveCoordinates.value = coords
                authRepository.updatePatientDynamicLocation(coords.latitude, coords.longitude)
            }
        }
    }

    fun updateSearchQuery(query: String) {
        _discoveryFilters.update { it.copy(query = query) }
    }

    fun selectCategory(category: String) {
        _discoveryFilters.update { it.copy(selectedCategory = category) }
    }

    fun setConsultationMode(mode: ConsultationType) {
        _discoveryFilters.update { it.copy(consultationMode = mode) }
    }

    fun setDistanceFilter(filter: DistanceFilter) {
        _discoveryFilters.update { it.copy(distanceFilter = filter) }
    }

    fun setManualCityFallback(city: String) {
        _discoveryFilters.update { it.copy(manualCityFallback = city) }
    }

    fun selectDoctor(doctorId: String) {
        _selectedDoctorId.value = doctorId
    }

    fun startBookingForDoctor(doctor: DoctorProfile, mode: ConsultationType) {
        _selectedDoctorId.value = doctor.doctorId
        val defaultDate = upcomingDateLabels().first()
        _selectedSlotDate.value = defaultDate
        val defaultSlot = doctor.availableSlots.firstOrNull() ?: "09:30 AM"
        val patientHistory = (patientProfileState.value as? UiState.Success)?.data?.medicalHistory.orEmpty()
        _bookingDraft.value = BookingDraft(
            doctorId = doctor.doctorId,
            consultationType = mode,
            appointmentDate = defaultDate,
            timeSlot = defaultSlot,
            symptoms = "",
            medicalHistory = patientHistory
        )
        _bookingStatus.value = BookingUiStatus()
    }

    fun updateDraftMode(mode: ConsultationType) {
        _bookingDraft.update { it.copy(consultationType = mode) }
    }

    fun updateDraftDate(dateLabel: String) {
        _selectedSlotDate.value = dateLabel
        _bookingDraft.update { it.copy(appointmentDate = dateLabel) }
    }

    fun updateDraftSlot(slot: String) {
        _bookingDraft.update { it.copy(timeSlot = slot) }
    }

    fun updateDraftSymptoms(symptoms: String) {
        _bookingDraft.update { it.copy(symptoms = symptoms) }
    }

    fun updateDraftHistory(history: String) {
        _bookingDraft.update { it.copy(medicalHistory = history) }
    }

    fun uploadDraftAttachment(uri: Uri) {
        viewModelScope.launch {
            _bookingStatus.update { it.copy(isUploadingAttachment = true, errorMessage = null) }
            val fileName = resolveFileName(uri)
            val result = bookingRepository.uploadMedicalAttachment(
                uri = uri,
                fileName = fileName,
                title = fileName,
                reportType = "PRESCRIPTION"
            )
            result.onSuccess { report ->
                _bookingDraft.update { draft ->
                    draft.copy(
                        uploadedAttachmentUrls = draft.uploadedAttachmentUrls + report.fileUrl,
                        uploadedAttachmentNames = draft.uploadedAttachmentNames + report.fileName
                    )
                }
                _bookingStatus.update { it.copy(isUploadingAttachment = false) }
            }.onFailure { err ->
                _bookingStatus.update {
                    it.copy(
                        isUploadingAttachment = false,
                        errorMessage = err.localizedMessage ?: "Failed to upload attachment."
                    )
                }
            }
        }
    }

    fun completeDemoPaymentAndSubmitBooking(doctor: DoctorProfile) {
        val draft = _bookingDraft.value
        val patient = (patientProfileState.value as? UiState.Success)?.data ?: PatientProfile(
            userId = currentUserId,
            name = "HomeoCare Patient"
        )
        if (draft.timeSlot.isBlank()) {
            _bookingStatus.update { it.copy(errorMessage = "Please select an available time slot.") }
            return
        }
        if (draft.symptoms.trim().isEmpty()) {
            _bookingStatus.update { it.copy(errorMessage = "Please describe your symptoms for the doctor.") }
            return
        }

        viewModelScope.launch {
            _bookingStatus.update { it.copy(isSubmitting = true, errorMessage = null, completedBookingId = null) }
            val result = bookingRepository.createAtomicBooking(
                patient = patient,
                doctor = doctor,
                consultationType = draft.consultationType,
                appointmentDate = draft.appointmentDate,
                timeSlot = draft.timeSlot,
                symptoms = draft.symptoms,
                medicalHistory = draft.medicalHistory,
                attachmentUrls = draft.uploadedAttachmentUrls
            )
            result.onSuccess { bookingId ->
                _bookingStatus.update {
                    it.copy(
                        isSubmitting = false,
                        completedBookingId = bookingId,
                        errorMessage = null
                    )
                }
            }.onFailure { err ->
                _bookingStatus.update {
                    it.copy(
                        isSubmitting = false,
                        errorMessage = friendlyFirestoreMessage(err, "Unable to complete booking.")
                    )
                }
            }
        }
    }

    fun clearBookingStatus() {
        _bookingStatus.value = BookingUiStatus()
    }

    fun setDashboardFilter(filter: DashboardBookingFilter) {
        _dashboardFilter.value = filter
    }

    fun selectBooking(bookingId: String?) {
        _selectedBookingId.value = bookingId
    }

    fun cancelBooking(booking: Booking) {
        viewModelScope.launch {
            bookingRepository.cancelBooking(booking)
                .onSuccess { _actionMessage.value = "Appointment cancelled and slot released." }
                .onFailure { err ->
                    _actionMessage.value = friendlyFirestoreMessage(err, "Could not cancel appointment.")
                }
        }
    }

    fun submitDoctorReview(doctorId: String, rating: Double, comment: String) {
        val patientName = (patientProfileState.value as? UiState.Success)?.data?.name ?: "Patient"
        viewModelScope.launch {
            doctorRepository.submitDoctorReview(doctorId, patientName, rating, comment)
                .onSuccess { _actionMessage.value = "Thank you for your review!" }
                .onFailure { err ->
                    _actionMessage.value = friendlyFirestoreMessage(err, "Failed to post review.")
                }
        }
    }

    fun savePatientProfile(
        name: String,
        age: Int,
        gender: String,
        phone: String,
        email: String,
        photoUrl: String,
        cityArea: String,
        medicalHistory: String,
        onComplete: (Boolean, String?) -> Unit = { _, _ -> }
    ) {
        viewModelScope.launch {
            val result = authRepository.savePatientRegistration(
                name = name,
                age = age,
                gender = gender,
                phone = phone,
                email = email,
                photoUrl = photoUrl,
                cityArea = cityArea,
                medicalHistory = medicalHistory
            )
            result.onSuccess {
                _actionMessage.value = "Profile saved."
                onComplete(true, null)
            }.onFailure { err ->
                val msg = friendlyFirestoreMessage(err, "Failed to save profile.")
                _actionMessage.value = msg
                onComplete(false, msg)
            }
        }
    }

    fun uploadPatientProfilePhoto(uri: Uri, onUploaded: (String) -> Unit) {
        viewModelScope.launch {
            bookingRepository.uploadPatientPhoto(uri)
                .onSuccess { url ->
                    onUploaded(url)
                    _actionMessage.value = "Profile photo uploaded."
                }
                .onFailure { err ->
                    _actionMessage.value = err.localizedMessage ?: "Failed to upload photo."
                }
        }
    }

    fun uploadStandaloneReport(uri: Uri, title: String, reportType: String) {
        viewModelScope.launch {
            val fileName = resolveFileName(uri)
            bookingRepository.uploadMedicalAttachment(
                uri = uri,
                fileName = fileName,
                title = title.ifBlank { fileName },
                reportType = reportType
            ).onSuccess {
                _actionMessage.value = "Medical report uploaded."
            }.onFailure { err ->
                _actionMessage.value = err.localizedMessage ?: "Failed to upload report."
            }
        }
    }

    fun deleteMedicalReport(reportId: String) {
        viewModelScope.launch {
            bookingRepository.deleteMedicalReport(reportId)
                .onSuccess { _actionMessage.value = "Report removed." }
                .onFailure { err -> _actionMessage.value = friendlyFirestoreMessage(err, "Failed to delete report.") }
        }
    }

    fun markNotificationRead(id: String) {
        viewModelScope.launch {
            bookingRepository.markNotificationRead(id)
        }
    }

    fun deleteNotification(id: String) {
        viewModelScope.launch {
            bookingRepository.deleteNotification(id)
        }
    }

    fun joinVideoConsultation(
        context: Context,
        booking: Booking,
        localSurface: SurfaceView,
        remoteSurface: SurfaceView
    ) {
        viewModelScope.launch {
            videoCallRepository.joinConsultation(context, booking, localSurface, remoteSurface)
        }
    }

    fun saveAgoraConfigAndJoin(
        context: Context,
        appId: String,
        tempToken: String,
        channelOverride: String = "",
        uidOverride: Int? = null,
        tokenServerUrl: String = "",
        booking: Booking,
        localSurface: SurfaceView,
        remoteSurface: SurfaceView
    ) {
        viewModelScope.launch {
            agoraPreferences.saveConfig(appId, tempToken, channelOverride, uidOverride, tokenServerUrl)
            videoCallRepository.joinConsultation(context, booking, localSurface, remoteSurface)
        }
    }

    fun simulateDoctorAccept(booking: Booking) {
        viewModelScope.launch {
            bookingRepository.simulatePresetDoctorDecision(booking, accept = true)
                .onSuccess { _actionMessage.value = "Accepted! You can now start consultation." }
                .onFailure { err ->
                    _actionMessage.value = friendlyFirestoreMessage(err, "Unable to accept booking.")
                }
        }
    }

    fun simulateDoctorReject(booking: Booking) {
        viewModelScope.launch {
            bookingRepository.simulatePresetDoctorDecision(booking, accept = false)
                .onSuccess { _actionMessage.value = "Marked Declined and released slot." }
                .onFailure { err ->
                    _actionMessage.value = friendlyFirestoreMessage(err, "Unable to decline booking.")
                }
        }
    }

    fun simulateDoctorComplete(booking: Booking) {
        viewModelScope.launch {
            bookingRepository.simulatePresetDoctorComplete(booking)
                .onSuccess { _actionMessage.value = "Marked Completed & Prescription added to Profile!" }
                .onFailure { err ->
                    _actionMessage.value = friendlyFirestoreMessage(err, "Unable to complete booking.")
                }
        }
    }

    fun toggleMic() = videoCallRepository.toggleMic()
    fun toggleCamera() = videoCallRepository.toggleCamera()
    fun toggleSpeakerphone() = videoCallRepository.toggleSpeakerphone()
    fun switchCamera() = videoCallRepository.switchCamera()
    fun endVideoCall() = videoCallRepository.endCall()
    fun resetVideoCallState() = videoCallRepository.resetState()

    fun signOut(credentialManager: CredentialManager) {
        viewModelScope.launch {
            videoCallRepository.destroyEngine()
            authRepository.signOut(credentialManager)
        }
    }

    fun clearActionMessage() {
        _actionMessage.value = null
    }

    private fun resolveFileName(uri: Uri): String {
        appContext.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (nameIdx != -1 && cursor.moveToFirst()) {
                return cursor.getString(nameIdx) ?: "file"
            }
        }
        return uri.lastPathSegment ?: "document_${System.currentTimeMillis()}"
    }

    override fun onCleared() {
        super.onCleared()
        videoCallRepository.destroyEngine()
    }

    companion object {
        fun upcomingDateLabels(days: Int = 7): List<String> {
            val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
            val cal = Calendar.getInstance()
            return (0 until days).map { offset ->
                if (offset > 0) cal.add(Calendar.DAY_OF_YEAR, 1)
                fmt.format(cal.time)
            }
        }

        fun formatFriendlyDateLabel(yyyyMmDd: String): String {
            return try {
                val parser = SimpleDateFormat("yyyy-MM-dd", Locale.US)
                val formatter = SimpleDateFormat("EEE, dd MMM", Locale.US)
                val date = parser.parse(yyyyMmDd) ?: return yyyyMmDd
                formatter.format(date)
            } catch (_: Exception) {
                yyyyMmDd
            }
        }

        fun provideFactory(context: Context, currentUserId: String): ViewModelProvider.Factory =
            viewModelFactory {
                initializer {
                    val appCtx = context.applicationContext
                    val db = FirebaseFirestore.getInstance(
                        appCtx.getString(R.string.firestore_database_id)
                    )
                    val agoraPrefs = AgoraPreferences(appCtx)
                    HomeoCareViewModel(
                        currentUserId = currentUserId,
                        appContext = appCtx,
                        authRepository = PatientAuthRepository(db),
                        doctorRepository = DoctorRepository(db),
                        bookingRepository = PatientBookingRepository(db),
                        videoCallRepository = VideoCallRepository(agoraPrefs),
                        agoraPreferences = agoraPrefs,
                        locationTracker = PatientLocationTracker(appCtx)
                    )
                }
            }
    }
}

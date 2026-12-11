package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Directions
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.Booking
import com.example.data.model.BookingStatus
import com.example.data.model.ConsultationType
import com.example.data.model.DashboardBookingFilter
import com.example.data.model.UiState
import com.example.data.repository.DoctorRepository
import com.example.location.LocationUtils
import com.example.ui.HomeoCareViewModel
import com.example.ui.components.BookingStatusPill
import com.example.ui.components.ConsultationTypePill
import com.example.ui.components.MaxWidthCenteredContainer
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.MapUiSettings
import com.google.maps.android.compose.Marker
import com.google.maps.android.compose.MarkerState
import com.google.maps.android.compose.rememberCameraPositionState

@Composable
fun MyAppointmentsScreen(
    viewModel: HomeoCareViewModel,
    onStartVideoCall: (String) -> Unit,
    onBrowseDoctors: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val bookingsState by viewModel.bookingsState.collectAsStateWithLifecycle()
    val activeFilter by viewModel.dashboardFilter.collectAsStateWithLifecycle()
    val liveCoords by viewModel.liveCoordinates.collectAsStateWithLifecycle()
    val profileState by viewModel.patientProfileState.collectAsStateWithLifecycle()

    var bookingToCancel by remember { mutableStateOf<Booking?>(null) }
    var physicalDetailBooking by remember { mutableStateOf<Booking?>(null) }

    val patientProfile = (profileState as? UiState.Success)?.data
    val patientLat = liveCoords?.latitude ?: patientProfile?.currentLatitude
    val patientLng = liveCoords?.longitude ?: patientProfile?.currentLongitude

    if (bookingToCancel != null) {
        val target = bookingToCancel!!
        AlertDialog(
            onDismissRequest = { bookingToCancel = null },
            title = { Text("Cancel Appointment?") },
            text = {
                Text(
                    "Cancel your consultation with ${target.doctorName} on ${HomeoCareViewModel.formatFriendlyDateLabel(target.appointmentDate)} at ${target.timeSlot}? The slot will be released and demo payment marked Refunded."
                )
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.cancelBooking(target)
                    bookingToCancel = null
                }) {
                    Text("Yes, Cancel")
                }
            },
            dismissButton = {
                TextButton(onClick = { bookingToCancel = null }) {
                    Text("Keep Booking")
                }
            }
        )
    }

    // Physical Consultation Detail Sheet / Dialog (Static Clinic Address + Map + Distance + Directions)
    if (physicalDetailBooking != null) {
        val b = physicalDetailBooking!!
        val distanceKm = if (patientLat != null && patientLng != null) {
            LocationUtils.distanceKm(patientLat, patientLng, b.clinicLatitude, b.clinicLongitude)
        } else null

        AlertDialog(
            onDismissRequest = { physicalDetailBooking = null },
            title = { Text("Physical Clinic Details") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    BookingStatusPill(b.parsedStatus)
                    Text(b.doctorName, style = MaterialTheme.typography.titleMedium)
                    Text(
                        "${HomeoCareViewModel.formatFriendlyDateLabel(b.appointmentDate)} · ${b.timeSlot}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    HorizontalDivider()
                    Text(b.clinicName, style = MaterialTheme.typography.labelLarge)
                    Text(
                        b.clinicAddress,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        "Distance from your current GPS: ${LocationUtils.formatDistance(distanceKm)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )

                    val clinicPos = LatLng(b.clinicLatitude, b.clinicLongitude)
                    if (LocationUtils.isMapsSdkKeyConfigured() &&
                        (b.clinicLatitude != 0.0 || b.clinicLongitude != 0.0)
                    ) {
                        val cameraState = rememberCameraPositionState {
                            position = CameraPosition.fromLatLngZoom(clinicPos, 15f)
                        }
                        GoogleMap(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(150.dp)
                                .clip(RoundedCornerShape(10.dp)),
                            cameraPositionState = cameraState,
                            uiSettings = MapUiSettings(zoomControlsEnabled = false)
                        ) {
                            Marker(state = MarkerState(position = clinicPos), title = b.clinicName)
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                LocationUtils.openClinicOnMap(
                                    context,
                                    b.clinicLatitude,
                                    b.clinicLongitude,
                                    b.clinicName
                                )
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Filled.Map, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Map")
                        }
                        Button(
                            onClick = {
                                LocationUtils.openClinicNavigation(
                                    context,
                                    b.clinicLatitude,
                                    b.clinicLongitude,
                                    b.clinicName
                                )
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Filled.Directions, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Navigate")
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { physicalDetailBooking = null }) {
                    Text("Close")
                }
            }
        )
    }

    MaxWidthCenteredContainer(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .windowInsetsPadding(WindowInsets.statusBars)
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "My Appointments",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onBackground
                )

                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(DashboardBookingFilter.entries, key = { it.name }) { tab ->
                        FilterChip(
                            selected = activeFilter == tab,
                            onClick = { viewModel.setDashboardFilter(tab) },
                            label = { Text(tab.label) },
                            modifier = Modifier.testTag("appt_tab_${tab.name.lowercase()}")
                        )
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            when (val state = bookingsState) {
                is UiState.Loading -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
                is UiState.Error -> {
                    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                        Text(state.message, color = MaterialTheme.colorScheme.error)
                    }
                }
                is UiState.Success -> {
                    val filtered = remember(state.data, activeFilter) {
                        state.data.filter { booking ->
                            when (activeFilter) {
                                DashboardBookingFilter.UPCOMING ->
                                    booking.parsedStatus in listOf(BookingStatus.PENDING, BookingStatus.ACCEPTED)
                                DashboardBookingFilter.PENDING ->
                                    booking.parsedStatus == BookingStatus.PENDING
                                DashboardBookingFilter.ACCEPTED ->
                                    booking.parsedStatus == BookingStatus.ACCEPTED
                                DashboardBookingFilter.PAST ->
                                    booking.parsedStatus == BookingStatus.COMPLETED
                                DashboardBookingFilter.CANCELLED ->
                                    booking.parsedStatus in listOf(BookingStatus.CANCELLED, BookingStatus.REJECTED)
                            }
                        }
                    }

                    if (filtered.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = "No ${activeFilter.label.lowercase()} appointments",
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Text(
                                    text = "Book an online video or physical clinic consultation with a verified homeopathy doctor.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Button(onClick = onBrowseDoctors) {
                                    Text("Find Doctors")
                                }
                            }
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(20.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            items(filtered, key = { it.id }) { booking ->
                                val distKm = if (patientLat != null && patientLng != null) {
                                    LocationUtils.distanceKm(
                                        patientLat,
                                        patientLng,
                                        booking.clinicLatitude,
                                        booking.clinicLongitude
                                    )
                                } else null

                                AppointmentItemCard(
                                    booking = booking,
                                    distanceKm = distKm,
                                    onJoinVideoCall = { onStartVideoCall(booking.id) },
                                    onViewPhysicalClinic = { physicalDetailBooking = booking },
                                    onNavigateClinic = {
                                        LocationUtils.openClinicNavigation(
                                            context,
                                            booking.clinicLatitude,
                                            booking.clinicLongitude,
                                            booking.clinicName
                                        )
                                    },
                                    onCancel = { bookingToCancel = booking },
                                    onDoctorAccept = { viewModel.simulateDoctorAccept(booking) },
                                    onDoctorReject = { viewModel.simulateDoctorReject(booking) },
                                    onDoctorComplete = { viewModel.simulateDoctorComplete(booking) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AppointmentItemCard(
    booking: Booking,
    distanceKm: Double?,
    onJoinVideoCall: () -> Unit,
    onViewPhysicalClinic: () -> Unit,
    onNavigateClinic: () -> Unit,
    onCancel: () -> Unit,
    onDoctorAccept: () -> Unit,
    onDoctorReject: () -> Unit,
    onDoctorComplete: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("appointment_card_${booking.id}")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                BookingStatusPill(booking.parsedStatus)
                ConsultationTypePill(booking.parsedType)
            }

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = booking.doctorName,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                if (booking.doctorSpecialization.isNotBlank()) {
                    Text(
                        text = booking.doctorSpecialization,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    Icons.Filled.CalendarMonth,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = "${HomeoCareViewModel.formatFriendlyDateLabel(booking.appointmentDate)} · ${booking.timeSlot}",
                    style = MaterialTheme.typography.bodyMedium
                )
            }

            // Status-specific info banner
            when (booking.parsedStatus) {
                BookingStatus.PENDING -> {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Waiting for doctor acceptance. You will receive a push notification once accepted.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
                BookingStatus.REJECTED -> {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Declined by doctor${if (booking.rejectionReason.isNotBlank()) ": ${booking.rejectionReason}" else ""}. Demo fee refunded.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
                else -> Unit
            }

            // Physical clinic block
            if (booking.parsedType == ConsultationType.PHYSICAL) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Filled.LocationOn, null, tint = MaterialTheme.colorScheme.primary)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(booking.clinicName, style = MaterialTheme.typography.labelMedium)
                            Text(
                                booking.clinicAddress,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                LocationUtils.formatDistance(distanceKm),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Fee ₹${booking.consultationFee} · ${booking.parsedPaymentStatus.label}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Actions row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (booking.canJoinVideoCall) {
                    Button(
                        onClick = onJoinVideoCall,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("join_video_call_${booking.id}")
                    ) {
                        Icon(Icons.Filled.Videocam, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Join Video Call")
                    }
                } else if (booking.parsedType == ConsultationType.PHYSICAL &&
                    booking.parsedStatus in listOf(BookingStatus.PENDING, BookingStatus.ACCEPTED)
                ) {
                    OutlinedButton(
                        onClick = onViewPhysicalClinic,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Filled.Map, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Clinic Map")
                    }
                    Button(
                        onClick = onNavigateClinic,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Filled.Directions, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Navigate")
                    }
                }

                if (booking.parsedStatus in listOf(BookingStatus.PENDING, BookingStatus.ACCEPTED)) {
                    OutlinedButton(
                        onClick = onCancel,
                        modifier = Modifier.testTag("cancel_booking_${booking.id}")
                    ) {
                        Text("Cancel")
                    }
                }
            }

            if (booking.doctorId in DoctorRepository.PRESET_DOCTOR_IDS &&
                booking.parsedStatus in listOf(BookingStatus.PENDING, BookingStatus.ACCEPTED)
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Doctor QA Simulator (Test Mode until Doctor App launches)",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                        if (booking.parsedStatus == BookingStatus.PENDING) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = onDoctorAccept,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("qa_accept_booking_${booking.id}")
                                ) {
                                    Icon(Icons.Filled.CheckCircle, null, Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Accept Booking")
                                }
                                OutlinedButton(
                                    onClick = onDoctorReject,
                                    modifier = Modifier.testTag("qa_reject_booking_${booking.id}")
                                ) {
                                    Text("Decline")
                                }
                            }
                        } else if (booking.parsedStatus == BookingStatus.ACCEPTED) {
                            OutlinedButton(
                                onClick = onDoctorComplete,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("qa_complete_booking_${booking.id}")
                            ) {
                                Icon(Icons.Filled.CheckCircle, null, Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Complete & Issue Sample Rx")
                            }
                        }
                    }
                }
            }
        }
    }
}

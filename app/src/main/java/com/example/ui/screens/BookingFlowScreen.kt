package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.outlined.LocalHospital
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.ConsultationType
import com.example.data.model.PaymentMethod
import com.example.data.model.UiState
import com.example.ui.HomeoCareViewModel
import com.example.ui.components.HomeoCareTopBackBar
import com.example.ui.components.MaxWidthCenteredContainer

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BookingFlowScreen(
    viewModel: HomeoCareViewModel,
    onBackClick: () -> Unit,
    onBookingConfirmedGoToAppointments: () -> Unit
) {
    val doctorState by viewModel.selectedDoctorState.collectAsStateWithLifecycle()
    val bookedSlots by viewModel.selectedDoctorBookedSlots.collectAsStateWithLifecycle()
    val draft by viewModel.bookingDraft.collectAsStateWithLifecycle()
    val status by viewModel.bookingStatus.collectAsStateWithLifecycle()

    val dateOptions = remember { HomeoCareViewModel.upcomingDateLabels(7) }

    // Zero-permission Photo Picker for prescriptions/reports
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) viewModel.uploadDraftAttachment(uri)
    }

    // Document picker for PDF lab reports
    val pdfPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) viewModel.uploadDraftAttachment(uri)
    }

    val doctor = (doctorState as? UiState.Success)?.data

    // Booking Confirmation Modal after Demo Payment + Atomic Transaction
    if (status.completedBookingId != null && doctor != null) {
        AlertDialog(
            onDismissRequest = {
                viewModel.clearBookingStatus()
                onBookingConfirmedGoToAppointments()
            },
            icon = {
                Icon(
                    imageVector = Icons.Filled.CheckCircle,
                    contentDescription = "Booking Submitted",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(44.dp)
                )
            },
            title = { Text("Appointment Requested!") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Demo Payment – No Real Money Deducted\nStatus: DEMO_PAID",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                    Text(
                        text = "Your ${draft.consultationType.label} request with ${doctor.name} for ${HomeoCareViewModel.formatFriendlyDateLabel(draft.appointmentDate)} at ${draft.timeSlot} has been sent to the doctor.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        text = "Current Appointment Status: PENDING — You will be notified as soon as the doctor accepts.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.clearBookingStatus()
                        onBookingConfirmedGoToAppointments()
                    },
                    modifier = Modifier.testTag("booking_done_button")
                ) {
                    Text("View My Appointments")
                }
            }
        )
    }

    Scaffold(
        topBar = {
            HomeoCareTopBackBar(
                title = "Book Consultation",
                subtitle = doctor?.name,
                onBackClick = onBackClick
            )
        },
        bottomBar = {
            if (doctor != null) {
                val fee = if (draft.consultationType == ConsultationType.ONLINE) {
                    doctor.feeOnline
                } else {
                    doctor.feePhysical
                }
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 2.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        MaxWidthCenteredContainer {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .windowInsetsPadding(WindowInsets.navigationBars)
                                    .padding(horizontal = 20.dp, vertical = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Consultation Fee (Demo Only)",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = "₹$fee",
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                Button(
                                    onClick = { viewModel.completeDemoPaymentAndSubmitBooking(doctor) },
                                    enabled = !status.isSubmitting && !status.isUploadingAttachment,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(52.dp)
                                        .testTag("pay_now_demo_button")
                                ) {
                                    if (status.isSubmitting) {
                                        CircularProgressIndicator(
                                            color = MaterialTheme.colorScheme.onPrimary,
                                            strokeWidth = 2.dp,
                                            modifier = Modifier.size(22.dp)
                                        )
                                    } else {
                                        Text("Pay Now (Demo) · ₹$fee & Request")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { innerPadding ->
        MaxWidthCenteredContainer(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (doctor == null) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            } else {
                val bookedTimesSet = remember(bookedSlots) {
                    bookedSlots.filter { it.booked }.map { it.timeSlot }.toSet()
                }
                val defaultSlots = doctor.availableSlots.ifEmpty {
                    listOf("09:30 AM", "11:00 AM", "01:00 PM", "04:00 PM", "06:00 PM")
                }

                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(20.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    // 1. Consultation Type
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text("1. Consultation Mode", style = MaterialTheme.typography.titleMedium)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    if (doctor.supportsOnline) {
                                        FilterChip(
                                            selected = draft.consultationType == ConsultationType.ONLINE,
                                            onClick = { viewModel.updateDraftMode(ConsultationType.ONLINE) },
                                            label = { Text("Online Video · ₹${doctor.feeOnline}") },
                                            leadingIcon = { Icon(Icons.Filled.Videocam, null, Modifier.size(18.dp)) },
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("booking_mode_online")
                                        )
                                    }
                                    if (doctor.supportsPhysical) {
                                        FilterChip(
                                            selected = draft.consultationType == ConsultationType.PHYSICAL,
                                            onClick = { viewModel.updateDraftMode(ConsultationType.PHYSICAL) },
                                            label = { Text("Clinic Visit · ₹${doctor.feePhysical}") },
                                            leadingIcon = { Icon(Icons.Outlined.LocalHospital, null, Modifier.size(18.dp)) },
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("booking_mode_physical")
                                        )
                                    }
                                }

                                if (draft.consultationType == ConsultationType.PHYSICAL) {
                                    Surface(
                                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(10.dp),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                Icons.Filled.LocationOn,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary
                                            )
                                            Column {
                                                Text(doctor.clinicName, style = MaterialTheme.typography.labelLarge)
                                                Text(
                                                    doctor.clinicAddress,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // 2. Date & Available Slot Selection (Atomic Anti-Double-Booking)
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Text("2. Select Date & Time Slot", style = MaterialTheme.typography.titleMedium)

                                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    items(dateOptions, key = { it }) { dateStr ->
                                        FilterChip(
                                            selected = draft.appointmentDate == dateStr,
                                            onClick = { viewModel.updateDraftDate(dateStr) },
                                            label = { Text(HomeoCareViewModel.formatFriendlyDateLabel(dateStr)) }
                                        )
                                    }
                                }

                                Text(
                                    text = "Live slot status (booked slots cannot be double-booked):",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )

                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    defaultSlots.forEach { slot ->
                                        val isBooked = slot in bookedTimesSet
                                        val isSelected = draft.timeSlot == slot && !isBooked
                                        Surface(
                                            color = when {
                                                isBooked -> MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.5f)
                                                isSelected -> MaterialTheme.colorScheme.primary
                                                else -> MaterialTheme.colorScheme.surfaceContainerLow
                                            },
                                            border = BorderStroke(
                                                1.dp,
                                                if (isSelected) MaterialTheme.colorScheme.primary
                                                else MaterialTheme.colorScheme.outlineVariant
                                            ),
                                            shape = RoundedCornerShape(10.dp),
                                            modifier = Modifier
                                                .clickable(enabled = !isBooked) {
                                                    viewModel.updateDraftSlot(slot)
                                                }
                                                .testTag("slot_chip_$slot")
                                        ) {
                                            Text(
                                                text = if (isBooked) "$slot (Booked)" else slot,
                                                style = MaterialTheme.typography.labelMedium,
                                                color = when {
                                                    isBooked -> MaterialTheme.colorScheme.onSurfaceVariant
                                                    isSelected -> MaterialTheme.colorScheme.onPrimary
                                                    else -> MaterialTheme.colorScheme.onSurface
                                                },
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // 3. Symptoms, Medical History & Prescriptions Upload
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Text("3. Symptoms & Medical Records", style = MaterialTheme.typography.titleMedium)

                                OutlinedTextField(
                                    value = draft.symptoms,
                                    onValueChange = viewModel::updateDraftSymptoms,
                                    label = { Text("Chief Symptoms & Duration *") },
                                    placeholder = { Text("Describe symptoms, triggers, sleep, and appetite...") },
                                    minLines = 3,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("booking_symptoms_input")
                                )

                                OutlinedTextField(
                                    value = draft.medicalHistory,
                                    onValueChange = viewModel::updateDraftHistory,
                                    label = { Text("Medical History & Current Remedies (Optional)") },
                                    minLines = 2,
                                    modifier = Modifier.fillMaxWidth()
                                )

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = {
                                            photoPickerLauncher.launch(
                                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                            )
                                        },
                                        enabled = !status.isUploadingAttachment,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(Icons.Filled.PhotoLibrary, null, Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Upload Photo")
                                    }
                                    OutlinedButton(
                                        onClick = { pdfPickerLauncher.launch(arrayOf("application/pdf", "image/*")) },
                                        enabled = !status.isUploadingAttachment,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(Icons.Filled.AttachFile, null, Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Upload PDF")
                                    }
                                }

                                if (status.isUploadingAttachment) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                        Text("Uploading attachment securely...", style = MaterialTheme.typography.bodySmall)
                                    }
                                }

                                if (draft.uploadedAttachmentNames.isNotEmpty()) {
                                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text("Attached Files:", style = MaterialTheme.typography.labelMedium)
                                        draft.uploadedAttachmentNames.forEach { fileName ->
                                            Surface(
                                                color = MaterialTheme.colorScheme.primaryContainer,
                                                shape = RoundedCornerShape(8.dp)
                                            ) {
                                                Text(
                                                    text = "✓ $fileName",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // 4. Demo Payment Notice (NO real bank / card / UPI input!)
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        Icons.Filled.Security,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = "Demo Payment – No Real Money Deducted",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                                Text(
                                    text = "Payment Method: ${PaymentMethod.DEMO_SIMULATED.label}. Clicking Pay Now simulates payment, marks status DEMO_PAID, and sends your request to the doctor for manual acceptance.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    if (!status.errorMessage.isNullOrBlank()) {
                        item {
                            Surface(
                                color = MaterialTheme.colorScheme.errorContainer,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = status.errorMessage!!,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

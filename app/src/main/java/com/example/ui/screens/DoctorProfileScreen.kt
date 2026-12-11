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
import androidx.compose.material.icons.filled.Directions
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.RateReview
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.outlined.LocalHospital
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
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
import com.example.data.model.ConsultationType
import com.example.data.model.DoctorProfile
import com.example.data.model.DoctorReview
import com.example.data.model.UiState
import com.example.location.LocationUtils
import com.example.ui.HomeoCareViewModel
import com.example.ui.components.HomeoCareImage
import com.example.ui.components.HomeoCareTopBackBar
import com.example.ui.components.MaxWidthCenteredContainer
import com.example.ui.components.RatingPill
import com.example.ui.components.VerifiedDoctorBadge
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.MapUiSettings
import com.google.maps.android.compose.Marker
import com.google.maps.android.compose.MarkerState
import com.google.maps.android.compose.rememberCameraPositionState

@Composable
fun DoctorProfileScreen(
    doctorId: String,
    viewModel: HomeoCareViewModel,
    onBackClick: () -> Unit,
    onBookConsultation: (DoctorProfile, ConsultationType) -> Unit
) {
    val context = LocalContext.current
    val doctorState by viewModel.selectedDoctorState.collectAsStateWithLifecycle()
    val reviewsState by viewModel.selectedDoctorReviewsState.collectAsStateWithLifecycle()
    val doctorsDistState by viewModel.doctorsWithDistance.collectAsStateWithLifecycle()

    var showReviewDialog by remember { mutableStateOf(false) }

    LaunchedEffect(doctorId) {
        viewModel.selectDoctor(doctorId)
    }

    val distanceKm = remember(doctorsDistState, doctorId) {
        (doctorsDistState as? UiState.Success)?.data
            ?.firstOrNull { it.doctor.doctorId == doctorId }?.distanceKm
    }

    if (showReviewDialog) {
        var ratingVal by remember { mutableDoubleStateOf(5.0) }
        var commentText by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showReviewDialog = false },
            title = { Text("Rate & Review Doctor") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Rating: ${ratingVal.toInt()} / 5 ★")
                    Slider(
                        value = ratingVal.toFloat(),
                        onValueChange = { ratingVal = it.toDouble() },
                        valueRange = 1f..5f,
                        steps = 3
                    )
                    OutlinedTextField(
                        value = commentText,
                        onValueChange = { commentText = it },
                        label = { Text("Share your consultation experience") },
                        minLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (commentText.isNotBlank()) {
                            viewModel.submitDoctorReview(doctorId, ratingVal.toInt().toDouble(), commentText)
                            showReviewDialog = false
                        }
                    }
                ) {
                    Text("Submit Review")
                }
            },
            dismissButton = {
                TextButton(onClick = { showReviewDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    Scaffold(
        topBar = {
            HomeoCareTopBackBar(
                title = "Doctor Profile",
                onBackClick = onBackClick
            )
        },
        bottomBar = {
            val doc = (doctorState as? UiState.Success)?.data
            if (doc != null) {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 2.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        MaxWidthCenteredContainer {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .windowInsetsPadding(WindowInsets.navigationBars)
                                    .padding(horizontal = 20.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                if (doc.supportsOnline) {
                                    OutlinedButton(
                                        onClick = { onBookConsultation(doc, ConsultationType.ONLINE) },
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                            .testTag("profile_book_online")
                                    ) {
                                        Icon(Icons.Filled.Videocam, null, Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Video ₹${doc.feeOnline}")
                                    }
                                }
                                if (doc.supportsPhysical) {
                                    Button(
                                        onClick = { onBookConsultation(doc, ConsultationType.PHYSICAL) },
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                            .testTag("profile_book_physical")
                                    ) {
                                        Icon(Icons.Outlined.LocalHospital, null, Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Book Clinic ₹${doc.feePhysical}")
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
            when (val state = doctorState) {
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
                    val doc = state.data
                    if (doc == null) {
                        Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                            Text("Doctor profile not found.")
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(20.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            // Hero Header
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
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            HomeoCareImage(
                                                url = doc.photoUrl,
                                                contentDescription = doc.name,
                                                modifier = Modifier.size(84.dp),
                                                shape = RoundedCornerShape(16.dp)
                                            )
                                            Column(
                                                modifier = Modifier.weight(1f),
                                                verticalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                Text(
                                                    text = doc.name,
                                                    style = MaterialTheme.typography.headlineSmall,
                                                    fontWeight = FontWeight.Bold
                                                )
                                                Text(
                                                    text = doc.qualifications,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                                Text(
                                                    text = doc.specialization,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                                Row(
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    if (doc.verified) VerifiedDoctorBadge()
                                                    RatingPill(doc.rating)
                                                }
                                            }
                                        }

                                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            StatColumn("Experience", "${doc.experienceYears}+ yrs")
                                            StatColumn("Clinic Fee", "₹${doc.feePhysical}")
                                            StatColumn("Online Fee", "₹${doc.feeOnline}")
                                            StatColumn("Distance", LocationUtils.formatDistance(distanceKm))
                                        }

                                        if (doc.about.isNotBlank()) {
                                            Text(
                                                text = doc.about,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }

                            // Registered Static Clinic Location & Google Map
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
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Icon(
                                                Icons.Filled.LocationOn,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary
                                            )
                                            Column {
                                                Text(
                                                    text = doc.clinicName,
                                                    style = MaterialTheme.typography.titleMedium,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                                Text(
                                                    text = "Verified Registered Clinic Location (Static)",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                        }

                                        Text(
                                            text = doc.clinicAddress,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )

                                        val clinicPos = LatLng(doc.clinicLatitude, doc.clinicLongitude)
                                        if (LocationUtils.isMapsSdkKeyConfigured() &&
                                            (doc.clinicLatitude != 0.0 || doc.clinicLongitude != 0.0)
                                        ) {
                                            val cameraState = rememberCameraPositionState {
                                                position = CameraPosition.fromLatLngZoom(clinicPos, 15f)
                                            }
                                            GoogleMap(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(180.dp)
                                                    .clip(RoundedCornerShape(12.dp)),
                                                cameraPositionState = cameraState,
                                                uiSettings = MapUiSettings(zoomControlsEnabled = true)
                                            ) {
                                                Marker(
                                                    state = MarkerState(position = clinicPos),
                                                    title = doc.clinicName,
                                                    snippet = doc.clinicAddress
                                                )
                                            }
                                        } else {
                                            Surface(
                                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                                shape = RoundedCornerShape(12.dp),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Column(modifier = Modifier.padding(12.dp)) {
                                                    Text(
                                                        text = "Pinned Clinic GPS: ${String.format("%.4f", doc.clinicLatitude)}, ${String.format("%.4f", doc.clinicLongitude)}",
                                                        style = MaterialTheme.typography.labelMedium,
                                                        color = MaterialTheme.colorScheme.onSurface
                                                    )
                                                    Text(
                                                        text = "Distance from your current location: ${LocationUtils.formatDistance(distanceKm)}",
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                            }
                                        }

                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            OutlinedButton(
                                                onClick = {
                                                    LocationUtils.openClinicOnMap(
                                                        context,
                                                        doc.clinicLatitude,
                                                        doc.clinicLongitude,
                                                        doc.clinicName
                                                    )
                                                },
                                                modifier = Modifier.weight(1f)
                                            ) {
                                                Icon(Icons.Filled.Map, null, Modifier.size(18.dp))
                                                Spacer(Modifier.width(6.dp))
                                                Text("View on Map")
                                            }
                                            Button(
                                                onClick = {
                                                    LocationUtils.openClinicNavigation(
                                                        context,
                                                        doc.clinicLatitude,
                                                        doc.clinicLongitude,
                                                        doc.clinicName
                                                    )
                                                },
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .testTag("doctor_navigate_button")
                                            ) {
                                                Icon(Icons.Filled.Directions, null, Modifier.size(18.dp))
                                                Spacer(Modifier.width(6.dp))
                                                Text("Navigate")
                                            }
                                        }
                                    }
                                }
                            }

                            // Available Time Slots Preview
                            if (doc.availableSlots.isNotEmpty()) {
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
                                            Text(
                                                text = "Daily Consultation Slots",
                                                style = MaterialTheme.typography.titleMedium
                                            )
                                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                items(doc.availableSlots, key = { it }) { slot ->
                                                    Surface(
                                                        color = MaterialTheme.colorScheme.primaryContainer,
                                                        shape = RoundedCornerShape(10.dp)
                                                    ) {
                                                        Text(
                                                            text = slot,
                                                            style = MaterialTheme.typography.labelMedium,
                                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            // Patient Reviews
                            item {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Patient Reviews",
                                        style = MaterialTheme.typography.titleLarge
                                    )
                                    TextButton(onClick = { showReviewDialog = true }) {
                                        Icon(Icons.Filled.RateReview, null, Modifier.size(18.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Write Review")
                                    }
                                }
                            }

                            when (val rState = reviewsState) {
                                is UiState.Loading -> item {
                                    CircularProgressIndicator(modifier = Modifier.padding(12.dp))
                                }
                                is UiState.Error -> item {
                                    Text(rState.message, color = MaterialTheme.colorScheme.error)
                                }
                                is UiState.Success -> {
                                    if (rState.data.isEmpty()) {
                                        item {
                                            Surface(
                                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                                shape = RoundedCornerShape(12.dp),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Text(
                                                    text = "No patient reviews yet. Be the first to review after your consultation.",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.padding(14.dp)
                                                )
                                            }
                                        }
                                    } else {
                                        items(rState.data, key = { it.id }) { rev ->
                                            ReviewCard(rev)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatColumn(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
            fontWeight = FontWeight.SemiBold
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun ReviewCard(review: DoctorReview) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = review.patientName,
                    style = MaterialTheme.typography.titleSmall
                )
                RatingPill(review.rating)
            }
            Text(
                text = review.comment,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

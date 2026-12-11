package com.example.ui.screens

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.outlined.LocalHospital
import androidx.compose.material.icons.outlined.MedicalInformation
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.Booking
import com.example.data.model.BookingStatus
import com.example.data.model.ConsultationType
import com.example.data.model.DoctorProfile
import com.example.data.model.DoctorWithDistance
import com.example.data.model.HomeopathyCategories
import com.example.data.model.UiState
import com.example.data.repository.DoctorRepository
import com.example.location.LocationUtils
import com.example.ui.HomeoCareViewModel
import com.example.ui.components.BookingStatusPill
import com.example.ui.components.ConsultationTypePill
import com.example.ui.components.HomeoCareImage
import com.example.ui.components.MaxWidthCenteredContainer
import com.example.ui.components.RatingPill
import com.example.ui.components.VerifiedDoctorBadge

@Composable
fun HomeScreen(
    viewModel: HomeoCareViewModel,
    onOpenNotifications: () -> Unit,
    onOpenDiscovery: (ConsultationType, String?) -> Unit,
    onOpenDoctorProfile: (String) -> Unit,
    onOpenAppointments: () -> Unit,
    onJoinVideoCall: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val profileState by viewModel.patientProfileState.collectAsStateWithLifecycle()
    val doctorsDistState by viewModel.doctorsWithDistance.collectAsStateWithLifecycle()
    val bookingsState by viewModel.bookingsState.collectAsStateWithLifecycle()
    val unreadCount by viewModel.unreadNotificationCount.collectAsStateWithLifecycle()
    val hasPermission by viewModel.locationPermissionGranted.collectAsStateWithLifecycle()
    val liveCoords by viewModel.liveCoordinates.collectAsStateWithLifecycle()
    val filters by viewModel.discoveryFilters.collectAsStateWithLifecycle()

    var showManualCityDialog by remember { mutableStateOf(false) }
    var searchDraft by remember { mutableStateOf("") }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val granted = (results[Manifest.permission.ACCESS_FINE_LOCATION] == true) ||
            (results[Manifest.permission.ACCESS_COARSE_LOCATION] == true)
        viewModel.onLocationPermissionResult(granted)
        if (!granted) {
            showManualCityDialog = true
        }
    }

    val patient = (profileState as? UiState.Success)?.data
    val firstName = patient?.name?.trim()?.substringBefore(" ")?.takeIf { it.isNotBlank() } ?: "Patient"

    if (showManualCityDialog) {
        var cityInput by remember { mutableStateOf(filters.manualCityFallback.ifBlank { patient?.cityArea.orEmpty() }) }
        AlertDialog(
            onDismissRequest = { showManualCityDialog = false },
            title = { Text("Enter City or Area") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "GPS permission was not granted. Enter your city or locality to filter clinic doctors manually.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = cityInput,
                        onValueChange = { cityInput = it },
                        label = { Text("City / Locality") },
                        placeholder = { Text("e.g. Bengaluru, Mumbai, Indiranagar") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.setManualCityFallback(cityInput.trim())
                    showManualCityDialog = false
                }) {
                    Text("Apply City")
                }
            },
            dismissButton = {
                TextButton(onClick = { showManualCityDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    MaxWidthCenteredContainer(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
            contentPadding = PaddingValues(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            // Top Greeting & Notifications Header
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .windowInsetsPadding(WindowInsets.statusBars)
                        .padding(horizontal = 20.dp, vertical = 12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Namaste, $firstName",
                                style = MaterialTheme.typography.headlineMedium,
                                color = MaterialTheme.colorScheme.onBackground,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "Pure Homeopathy · Safe Constitutional Care",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(
                            onClick = onOpenNotifications,
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
                                .testTag("home_notifications_button")
                        ) {
                            BadgedBox(
                                badge = {
                                    if (unreadCount > 0) {
                                        Badge { Text(unreadCount.coerceAtMost(99).toString()) }
                                    }
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Notifications,
                                    contentDescription = "Notifications",
                                    tint = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // Dynamic Patient GPS Status Pill
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                if (!hasPermission) {
                                    locationPermissionLauncher.launch(
                                        arrayOf(
                                            Manifest.permission.ACCESS_FINE_LOCATION,
                                            Manifest.permission.ACCESS_COARSE_LOCATION
                                        )
                                    )
                                } else {
                                    viewModel.refreshPatientLocation()
                                }
                            }
                            .testTag("home_location_banner")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = if (hasPermission) Icons.Filled.MyLocation else Icons.Filled.LocationOn,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                val locLabel = when {
                                    liveCoords != null ->
                                        "Live GPS active (${String.format("%.3f", liveCoords!!.latitude)}, ${String.format("%.3f", liveCoords!!.longitude)})"
                                    hasPermission -> "Detecting your live GPS location..."
                                    filters.manualCityFallback.isNotBlank() -> "Manual area: ${filters.manualCityFallback}"
                                    else -> "Enable GPS to discover nearby clinics"
                                }
                                Text(
                                    text = locLabel,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text(
                                text = if (hasPermission) "Refresh" else "Enable / City",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // Search Bar
                    OutlinedTextField(
                        value = searchDraft,
                        onValueChange = { searchDraft = it },
                        placeholder = { Text("Search doctors, remedies, or specializations") },
                        leadingIcon = {
                            Icon(Icons.Filled.Search, contentDescription = null)
                        },
                        trailingIcon = {
                            if (searchDraft.isNotBlank()) {
                                TextButton(onClick = {
                                    viewModel.updateSearchQuery(searchDraft)
                                    onOpenDiscovery(ConsultationType.ONLINE, null)
                                }) {
                                    Text("Find")
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("home_search_input")
                    )
                }
            }

            // Quick Consultation Cards: Online Video & Physical Clinic Visit
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    QuickConsultOptionCard(
                        title = "Online Video\nConsultation",
                        subtitle = "Consult doctors anywhere via Agora video",
                        icon = Icons.Filled.Videocam,
                        isPrimary = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("quick_online_consult"),
                        onClick = { onOpenDiscovery(ConsultationType.ONLINE, "All") }
                    )
                    QuickConsultOptionCard(
                        title = "Physical\nClinic Visit",
                        subtitle = "Nearby clinics using verified coordinates",
                        icon = Icons.Outlined.LocalHospital,
                        isPrimary = false,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("quick_physical_visit"),
                        onClick = { onOpenDiscovery(ConsultationType.PHYSICAL, "All") }
                    )
                }
            }

            // Upcoming Appointments Preview
            item {
                when (val bState = bookingsState) {
                    is UiState.Success -> {
                        val upcoming = bState.data.filter {
                            it.parsedStatus in listOf(BookingStatus.PENDING, BookingStatus.ACCEPTED)
                        }
                        if (upcoming.isNotEmpty()) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                SectionHeaderRow(
                                    title = "Upcoming Appointments",
                                    actionLabel = "View all (${upcoming.size})",
                                    onActionClick = onOpenAppointments
                                )
                                LazyRow(
                                    contentPadding = PaddingValues(horizontal = 20.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    items(upcoming.take(5), key = { it.id }) { booking ->
                                        UpcomingBookingCard(
                                            booking = booking,
                                            onOpenAppointments = onOpenAppointments,
                                            onJoinCall = { onJoinVideoCall(booking.id) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                    else -> Unit
                }
            }

            // Homeopathy Categories
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionHeaderRow(
                        title = "Homeopathy Categories",
                        actionLabel = "Browse all",
                        onActionClick = { onOpenDiscovery(ConsultationType.ONLINE, "All") }
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(HomeopathyCategories.items, key = { it.id }) { cat ->
                            Card(
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                                ),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .width(156.dp)
                                    .clickable {
                                        onOpenDiscovery(ConsultationType.ONLINE, cat.queryKeyword)
                                    }
                                    .testTag("category_${cat.id}")
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.MedicalInformation,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = cat.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = cat.subtitle,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Nearby Doctors & Featured Doctors
            item {
                when (val dState = doctorsDistState) {
                    is UiState.Loading -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(32.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator()
                        }
                    }
                    is UiState.Error -> {
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp)
                        ) {
                            Text(
                                text = dState.message,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(16.dp)
                            )
                        }
                    }
                    is UiState.Success -> {
                        val allDoctors = dState.data
                        if (allDoctors.isEmpty()) {
                            EmptyRegisteredDoctorsCard(
                                modifier = Modifier.padding(horizontal = 20.dp),
                                onExploreClick = { onOpenDiscovery(ConsultationType.ONLINE, "All") }
                            )
                        } else {
                            val nearby = allDoctors
                                .filter { it.doctor.supportsPhysical }
                                .sortedWith(
                                    compareBy<DoctorWithDistance> { it.doctor.doctorId in DoctorRepository.PRESET_DOCTOR_IDS }
                                        .thenBy { it.distanceKm ?: Double.MAX_VALUE }
                                )
                                .take(20)
                            val featured = allDoctors
                                .sortedWith(
                                    compareBy<DoctorWithDistance> { it.doctor.doctorId in DoctorRepository.PRESET_DOCTOR_IDS }
                                        .thenByDescending { it.doctor.verified }
                                        .thenByDescending { it.doctor.rating }
                                )
                                .take(20)

                            Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
                                if (nearby.isNotEmpty()) {
                                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        SectionHeaderRow(
                                            title = "Nearby Clinic Doctors",
                                            actionLabel = "Filter distance",
                                            onActionClick = { onOpenDiscovery(ConsultationType.PHYSICAL, "All") }
                                        )
                                        Column(
                                            modifier = Modifier.padding(horizontal = 20.dp),
                                            verticalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            nearby.forEach { item ->
                                                HomeDoctorRowCard(
                                                    item = item,
                                                    onClick = { onOpenDoctorProfile(item.doctor.doctorId) }
                                                )
                                            }
                                        }
                                    }
                                }

                                if (featured.isNotEmpty()) {
                                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        SectionHeaderRow(
                                            title = "Featured Homeopaths",
                                            actionLabel = "All online",
                                            onActionClick = { onOpenDiscovery(ConsultationType.ONLINE, "All") }
                                        )
                                        LazyRow(
                                            contentPadding = PaddingValues(horizontal = 20.dp),
                                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                                        ) {
                                            items(featured, key = { it.doctor.doctorId }) { item ->
                                                FeaturedDoctorCard(
                                                    doctor = item.doctor,
                                                    onClick = { onOpenDoctorProfile(item.doctor.doctorId) }
                                                )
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
}

@Composable
private fun QuickConsultOptionCard(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    isPrimary: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bg = if (isPrimary) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerLow
    val fg = if (isPrimary) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
    val subColor = if (isPrimary) {
        MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f)
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = bg),
        border = if (isPrimary) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shape = RoundedCornerShape(16.dp),
        modifier = modifier.clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(
                        if (isPrimary) MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.16f)
                        else MaterialTheme.colorScheme.primaryContainer
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (isPrimary) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = fg,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = subColor,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun SectionHeaderRow(
    title: String,
    actionLabel: String,
    onActionClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onBackground
        )
        TextButton(onClick = onActionClick) {
            Text(actionLabel)
        }
    }
}

@Composable
private fun UpcomingBookingCard(
    booking: Booking,
    onOpenAppointments: () -> Unit,
    onJoinCall: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .width(290.dp)
            .clickable(onClick = onOpenAppointments)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                BookingStatusPill(booking.parsedStatus)
                ConsultationTypePill(booking.parsedType)
            }
            Text(
                text = booking.doctorName,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.CalendarMonth,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = "${HomeoCareViewModel.formatFriendlyDateLabel(booking.appointmentDate)} · ${booking.timeSlot}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (booking.canJoinVideoCall) {
                Button(
                    onClick = onJoinCall,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Filled.Videocam, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Join Video Consultation")
                }
            } else {
                Text(
                    text = if (booking.parsedStatus == BookingStatus.PENDING) {
                        "Awaiting doctor acceptance"
                    } else {
                        booking.clinicAddress
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun HomeDoctorRowCard(
    item: DoctorWithDistance,
    onClick: () -> Unit
) {
    val doc = item.doctor
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("home_doctor_${doc.doctorId}")
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            HomeoCareImage(
                url = doc.photoUrl,
                contentDescription = doc.name,
                modifier = Modifier.size(64.dp),
                shape = RoundedCornerShape(12.dp)
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = doc.name,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (doc.verified) {
                        VerifiedDoctorBadge()
                    }
                }
                Text(
                    text = "${doc.qualifications} · ${doc.experienceYears} yrs",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = doc.clinicAddress,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = LocationUtils.formatDistance(item.distanceKm),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "Clinic ₹${doc.feePhysical} · Video ₹${doc.feeOnline}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
}

@Composable
private fun FeaturedDoctorCard(
    doctor: DoctorProfile,
    onClick: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .width(210.dp)
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                HomeoCareImage(
                    url = doctor.photoUrl,
                    contentDescription = doctor.name,
                    modifier = Modifier.size(56.dp),
                    shape = CircleShape
                )
                RatingPill(doctor.rating)
            }
            Text(
                text = doctor.name,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = doctor.specialization,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "Online ₹${doctor.feeOnline} · ${doctor.experienceYears} yrs exp",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}

@Composable
private fun EmptyRegisteredDoctorsCard(
    onExploreClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shape = RoundedCornerShape(16.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Waiting for Verified Homeopathy Doctors",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "Doctors registered from the HomeoCare Doctor App appear here automatically with their permanent clinic GPS coordinates, consultation fees, and live slots.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedButton(onClick = onExploreClick) {
                Text("Open Doctor Discovery")
            }
        }
    }
}

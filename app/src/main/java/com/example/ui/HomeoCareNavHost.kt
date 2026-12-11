package com.example.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.data.model.ConsultationType
import com.example.ui.components.BottomNavTab
import com.example.ui.components.HomeoCareBottomBar
import com.example.ui.screens.AgoraVideoCallScreen
import com.example.ui.screens.BookingFlowScreen
import com.example.ui.screens.DoctorDiscoveryScreen
import com.example.ui.screens.DoctorProfileScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.MyAppointmentsScreen
import com.example.ui.screens.NotificationsScreen
import com.example.ui.screens.PatientProfileScreen

object PatientRoutes {
    const val HOME = "home"
    const val DOCTORS = "doctors"
    const val APPOINTMENTS = "appointments"
    const val PROFILE = "profile"
    const val DOCTOR_PROFILE = "doctor_profile/{doctorId}"
    const val BOOKING_FLOW = "booking_flow"
    const val VIDEO_CALL = "video_call/{bookingId}"
    const val NOTIFICATIONS = "notifications"

    fun doctorProfile(doctorId: String) = "doctor_profile/$doctorId"
    fun videoCall(bookingId: String) = "video_call/$bookingId"
}

@Composable
fun HomeoCareNavHost(
    viewModel: HomeoCareViewModel
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: PatientRoutes.HOME
    val snackbarHostState = remember { SnackbarHostState() }
    val actionMessage by viewModel.actionMessage.collectAsStateWithLifecycle()
    val profileState by viewModel.patientProfileState.collectAsStateWithLifecycle()
    var registrationDismissed by remember { androidx.compose.runtime.mutableStateOf(false) }

    val patientProfile = (profileState as? com.example.data.model.UiState.Success)?.data
    if (patientProfile != null &&
        patientProfile.age == 0 &&
        patientProfile.gender.isBlank() &&
        !registrationDismissed
    ) {
        com.example.ui.screens.PatientProfileEditDialog(
            initial = patientProfile,
            viewModel = viewModel,
            onDismiss = { registrationDismissed = true }
        )
    }

    LaunchedEffect(actionMessage) {
        val msg = actionMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearActionMessage()
        }
    }

    val activeBottomTab = when (currentRoute) {
        PatientRoutes.HOME -> BottomNavTab.HOME
        PatientRoutes.DOCTORS -> BottomNavTab.DOCTORS
        PatientRoutes.APPOINTMENTS -> BottomNavTab.APPOINTMENTS
        PatientRoutes.PROFILE -> BottomNavTab.PROFILE
        else -> null
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            if (activeBottomTab != null) {
                HomeoCareBottomBar(
                    currentTab = activeBottomTab,
                    onTabSelected = { tab ->
                        val targetRoute = when (tab) {
                            BottomNavTab.HOME -> PatientRoutes.HOME
                            BottomNavTab.DOCTORS -> PatientRoutes.DOCTORS
                            BottomNavTab.APPOINTMENTS -> PatientRoutes.APPOINTMENTS
                            BottomNavTab.PROFILE -> PatientRoutes.PROFILE
                        }
                        if (currentRoute != targetRoute) {
                            navController.navigate(targetRoute) {
                                popUpTo(PatientRoutes.HOME) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        }
                    }
                )
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            NavHost(
                navController = navController,
                startDestination = PatientRoutes.HOME
            ) {
                composable(PatientRoutes.HOME) {
                    HomeScreen(
                        viewModel = viewModel,
                        onOpenNotifications = {
                            navController.navigate(PatientRoutes.NOTIFICATIONS)
                        },
                        onOpenDiscovery = { mode, category ->
                            viewModel.setConsultationMode(mode)
                            if (category != null) {
                                viewModel.selectCategory(category)
                            }
                            navController.navigate(PatientRoutes.DOCTORS) {
                                popUpTo(PatientRoutes.HOME) { saveState = true }
                                launchSingleTop = true
                            }
                        },
                        onOpenDoctorProfile = { doctorId ->
                            navController.navigate(PatientRoutes.doctorProfile(doctorId))
                        },
                        onOpenAppointments = {
                            navController.navigate(PatientRoutes.APPOINTMENTS) {
                                popUpTo(PatientRoutes.HOME) { saveState = true }
                                launchSingleTop = true
                            }
                        },
                        onJoinVideoCall = { bookingId ->
                            navController.navigate(PatientRoutes.videoCall(bookingId))
                        }
                    )
                }

                composable(PatientRoutes.DOCTORS) {
                    DoctorDiscoveryScreen(
                        viewModel = viewModel,
                        onOpenDoctorProfile = { doctorId ->
                            navController.navigate(PatientRoutes.doctorProfile(doctorId))
                        },
                        onBookDoctor = { doctor, mode ->
                            viewModel.startBookingForDoctor(doctor, mode)
                            navController.navigate(PatientRoutes.BOOKING_FLOW)
                        }
                    )
                }

                composable(
                    route = PatientRoutes.DOCTOR_PROFILE,
                    arguments = listOf(navArgument("doctorId") { type = NavType.StringType })
                ) { entry ->
                    val doctorId = entry.arguments?.getString("doctorId").orEmpty()
                    DoctorProfileScreen(
                        doctorId = doctorId,
                        viewModel = viewModel,
                        onBackClick = { navController.popBackStack() },
                        onBookConsultation = { doctor, mode ->
                            viewModel.startBookingForDoctor(doctor, mode)
                            navController.navigate(PatientRoutes.BOOKING_FLOW)
                        }
                    )
                }

                composable(PatientRoutes.BOOKING_FLOW) {
                    BookingFlowScreen(
                        viewModel = viewModel,
                        onBackClick = { navController.popBackStack() },
                        onBookingConfirmedGoToAppointments = {
                            navController.navigate(PatientRoutes.APPOINTMENTS) {
                                popUpTo(PatientRoutes.HOME) { saveState = true }
                                launchSingleTop = true
                            }
                        }
                    )
                }

                composable(PatientRoutes.APPOINTMENTS) {
                    MyAppointmentsScreen(
                        viewModel = viewModel,
                        onStartVideoCall = { bookingId ->
                            navController.navigate(PatientRoutes.videoCall(bookingId))
                        },
                        onBrowseDoctors = {
                            navController.navigate(PatientRoutes.DOCTORS) {
                                popUpTo(PatientRoutes.HOME) { saveState = true }
                                launchSingleTop = true
                            }
                        }
                    )
                }

                composable(
                    route = PatientRoutes.VIDEO_CALL,
                    arguments = listOf(navArgument("bookingId") { type = NavType.StringType })
                ) { entry ->
                    val bookingId = entry.arguments?.getString("bookingId").orEmpty()
                    AgoraVideoCallScreen(
                        bookingId = bookingId,
                        viewModel = viewModel,
                        onExitCall = { navController.popBackStack() }
                    )
                }

                composable(PatientRoutes.NOTIFICATIONS) {
                    NotificationsScreen(
                        viewModel = viewModel,
                        onBackClick = { navController.popBackStack() },
                        onOpenAppointments = {
                            navController.navigate(PatientRoutes.APPOINTMENTS) {
                                popUpTo(PatientRoutes.HOME) { saveState = true }
                                launchSingleTop = true
                            }
                        }
                    )
                }

                composable(PatientRoutes.PROFILE) {
                    PatientProfileScreen(
                        viewModel = viewModel,
                        onOpenNotifications = {
                            navController.navigate(PatientRoutes.NOTIFICATIONS)
                        }
                    )
                }
            }
        }
    }
}

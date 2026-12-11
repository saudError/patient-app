package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.view.SurfaceView
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.VideocamOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.AgoraTokenInspector
import com.example.data.model.AgoraCallState
import com.example.data.model.UiState
import com.example.ui.HomeoCareViewModel

@Composable
fun AgoraVideoCallScreen(
    bookingId: String,
    viewModel: HomeoCareViewModel,
    onExitCall: () -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val bookingsState by viewModel.bookingsState.collectAsStateWithLifecycle()
    val callState by viewModel.agoraCallState.collectAsStateWithLifecycle()
    val micMuted by viewModel.micMuted.collectAsStateWithLifecycle()
    val cameraEnabled by viewModel.cameraEnabled.collectAsStateWithLifecycle()
    val speakerEnabled by viewModel.speakerEnabled.collectAsStateWithLifecycle()
    val savedAgoraConfig by viewModel.agoraConfig.collectAsStateWithLifecycle()

    val booking = (bookingsState as? UiState.Success)?.data?.firstOrNull { it.id == bookingId }
    var showConfigEditor by remember { mutableStateOf(false) }

    var hasMediaPermissions by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        )
    }

    val mediaPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        hasMediaPermissions = (result[Manifest.permission.CAMERA] == true) &&
            (result[Manifest.permission.RECORD_AUDIO] == true)
    }

    val localSurface = remember { SurfaceView(context).apply { setZOrderMediaOverlay(true) } }
    val remoteSurface = remember { SurfaceView(context) }

    LaunchedEffect(Unit) {
        if (!hasMediaPermissions) {
            mediaPermissionLauncher.launch(
                arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)
            )
        }
    }

    LaunchedEffect(hasMediaPermissions, booking?.id, booking?.status) {
        if (hasMediaPermissions && booking != null && !showConfigEditor) {
            viewModel.joinVideoConsultation(context, booking, localSurface, remoteSurface)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            viewModel.resetVideoCallState()
        }
    }

    BackHandler {
        viewModel.endVideoCall()
        onExitCall()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0F171A))
    ) {
        // Remote Participant Video Surface
        if (hasMediaPermissions) {
            AndroidView(
                factory = { remoteSurface },
                modifier = Modifier.fillMaxSize()
            )
        }

        // Top Consultation Status Banner + Local PiP Preview
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Surface(
                color = Color(0xCC1B2A2E),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f)
            ) {
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = booking?.doctorName ?: "Video Consultation",
                            style = MaterialTheme.typography.titleSmall,
                            color = Color.White,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            onClick = { showConfigEditor = !showConfigEditor },
                            modifier = Modifier
                                .size(32.dp)
                                .testTag("agora_setup_button")
                        ) {
                            Icon(
                                Icons.Filled.Settings,
                                contentDescription = "Video Room Settings",
                                tint = Color(0xFF77D8B8),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    val statusText = when (val s = callState) {
                        AgoraCallState.Idle -> "Initializing Agora RTC..."
                        AgoraCallState.FetchingToken -> "Requesting consultation token..."
                        is AgoraCallState.NeedsConfig -> "Agora Setup / Token Required"
                        AgoraCallState.Connecting -> "Joining consultation room..."
                        is AgoraCallState.WaitingForDoctor -> "Connected · Waiting for 2nd participant..."
                        is AgoraCallState.Connected -> if (s.remoteVideoMuted) {
                            "Connected · Remote Video Paused (UID ${s.remoteUid})"
                        } else {
                            "Live 1-to-1 Video Connected (UID ${s.remoteUid})"
                        }
                        AgoraCallState.Reconnecting -> "Connection weak · Reconnecting..."
                        is AgoraCallState.Ended -> s.reason
                        is AgoraCallState.Failed -> "Connection issue"
                    }
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFF77D8B8)
                    )
                    val displayChannel = when (val s = callState) {
                        is AgoraCallState.WaitingForDoctor -> s.channelName
                        is AgoraCallState.Connected -> s.channelName
                        is AgoraCallState.NeedsConfig -> s.channelName
                        else -> savedAgoraConfig.channelOverride.ifBlank { booking?.videoChannelName.orEmpty() }
                    }.ifBlank { booking?.videoChannelName.orEmpty() }

                    val displayLocalUid = when (val s = callState) {
                        is AgoraCallState.WaitingForDoctor -> s.localUid
                        is AgoraCallState.Connected -> s.localUid
                        else -> savedAgoraConfig.uidOverride ?: 0
                    }

                    if (displayChannel.isNotBlank()) {
                        Text(
                            text = if (displayLocalUid != 0) {
                                "Channel: $displayChannel · Local UID: $displayLocalUid"
                            } else {
                                "Channel: $displayChannel"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFFB4C7C0)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.width(10.dp))

            if (hasMediaPermissions) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.5.dp, Color(0xFF77D8B8)),
                    modifier = Modifier
                        .width(96.dp)
                        .height(134.dp)
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        AndroidView(
                            factory = { localSurface },
                            modifier = Modifier.fillMaxSize()
                        )
                        if (!cameraEnabled) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(Color(0xEE152024)),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Icon(
                                        Icons.Filled.VideocamOff,
                                        contentDescription = "Local camera off",
                                        tint = Color(0xFF77D8B8),
                                        modifier = Modifier.size(24.dp)
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = "Cam Off",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Config / Temp Token Setup Overlay or Center Remote States
        val currentNeedsConfig = callState as? AgoraCallState.NeedsConfig
        if (showConfigEditor || currentNeedsConfig != null) {
            val defaultChannel = currentNeedsConfig?.channelName
                ?: savedAgoraConfig.channelOverride.ifBlank { booking?.videoChannelName ?: "hc_room_$bookingId" }

            var appIdInput by remember(savedAgoraConfig.appId) {
                mutableStateOf(savedAgoraConfig.appId)
            }
            var tempTokenInput by remember(savedAgoraConfig.tempToken) {
                mutableStateOf(savedAgoraConfig.tempToken)
            }
            var channelInput by remember(defaultChannel) {
                mutableStateOf(defaultChannel)
            }
            var uidInput by remember(savedAgoraConfig.uidOverride) {
                mutableStateOf(savedAgoraConfig.uidOverride?.toString() ?: "")
            }
            var tokenServerInput by remember(savedAgoraConfig.tokenServerUrl) {
                mutableStateOf(savedAgoraConfig.tokenServerUrl)
            }

            Surface(
                color = Color(0xF5152024),
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, Color(0xFF2E4247)),
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(20.dp)
                    .fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .verticalScroll(rememberScrollState())
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Agora Live Video Setup",
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White
                    )
                    Text(
                        text = currentNeedsConfig?.message
                            ?: "In Agora Console -> Manage credentials -> Generate Temp Token using the same Channel and RTC UID (use distinct UIDs for two participants).",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFB4C7C0)
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Channel: $channelInput",
                            style = MaterialTheme.typography.labelMedium,
                            color = Color(0xFF77D8B8),
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = {
                            clipboard.setText(AnnotatedString(channelInput))
                        }) {
                            Icon(Icons.Filled.ContentCopy, null, Modifier.size(16.dp), tint = Color(0xFF77D8B8))
                            Spacer(Modifier.width(4.dp))
                            Text("Copy", color = Color(0xFF77D8B8))
                        }
                    }

                    OutlinedTextField(
                        value = appIdInput,
                        onValueChange = { appIdInput = it.trim() },
                        label = { Text("Agora App ID (NOT Certificate)") },
                        placeholder = { Text("32-char App ID from Agora Console") },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White,
                            focusedBorderColor = Color(0xFF77D8B8),
                            unfocusedBorderColor = Color(0xFF4A5E6D),
                            focusedLabelColor = Color(0xFF77D8B8),
                            unfocusedLabelColor = Color(0xFFB4C7C0)
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("agora_app_id_input")
                    )

                    OutlinedTextField(
                        value = tempTokenInput,
                        onValueChange = { raw ->
                            val cleaned = AgoraTokenInspector.sanitizeToken(raw)
                            tempTokenInput = cleaned
                            val parsed = AgoraTokenInspector.parseToken007(cleaned)
                            if (parsed != null) {
                                if (parsed.appId.isNotBlank()) appIdInput = parsed.appId
                                if (parsed.channelName.isNotBlank()) channelInput = parsed.channelName
                                if (parsed.rtcUid > 0) uidInput = parsed.rtcUid.toString()
                            }
                        },
                        label = { Text("Console Temp Token (blank if Testing Mode)") },
                        placeholder = { Text("Paste 007... token matching channel & UID") },
                        maxLines = 2,
                        trailingIcon = if (tempTokenInput.isNotEmpty()) {
                            {
                                TextButton(onClick = { tempTokenInput = "" }) {
                                    Text("Clear", color = Color(0xFF77D8B8))
                                }
                            }
                        } else null,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White,
                            focusedBorderColor = Color(0xFF77D8B8),
                            unfocusedBorderColor = Color(0xFF4A5E6D),
                            focusedLabelColor = Color(0xFF77D8B8),
                            unfocusedLabelColor = Color(0xFFB4C7C0)
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("agora_temp_token_input")
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = channelInput,
                            onValueChange = { channelInput = it.trim() },
                            label = { Text("Channel") },
                            singleLine = true,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = Color.White,
                                unfocusedTextColor = Color.White,
                                focusedBorderColor = Color(0xFF77D8B8),
                                unfocusedBorderColor = Color(0xFF4A5E6D),
                                focusedLabelColor = Color(0xFF77D8B8),
                                unfocusedLabelColor = Color(0xFFB4C7C0)
                            ),
                            modifier = Modifier
                                .weight(1.5f)
                                .testTag("agora_channel_input")
                        )
                        OutlinedTextField(
                            value = uidInput,
                            onValueChange = { uidInput = it.filter { ch -> ch.isDigit() }.take(9) },
                            label = { Text("UID (opt)") },
                            placeholder = { Text("0") },
                            singleLine = true,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = Color.White,
                                unfocusedTextColor = Color.White,
                                focusedBorderColor = Color(0xFF77D8B8),
                                unfocusedBorderColor = Color(0xFF4A5E6D),
                                focusedLabelColor = Color(0xFF77D8B8),
                                unfocusedLabelColor = Color(0xFFB4C7C0)
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("agora_uid_input")
                        )
                    }

                    OutlinedTextField(
                        value = tokenServerInput,
                        onValueChange = { tokenServerInput = it.trim() },
                        label = { Text("Token Server URL (optional)") },
                        placeholder = { Text("https://your-token-server.onrender.com") },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White,
                            focusedBorderColor = Color(0xFF77D8B8),
                            unfocusedBorderColor = Color(0xFF4A5E6D),
                            focusedLabelColor = Color(0xFF77D8B8),
                            unfocusedLabelColor = Color(0xFFB4C7C0)
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("agora_token_server_input")
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                showConfigEditor = false
                                if (currentNeedsConfig != null) {
                                    viewModel.endVideoCall()
                                    onExitCall()
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(if (currentNeedsConfig != null) "Close" else "Cancel", color = Color.White)
                        }
                        Button(
                            onClick = {
                                if (booking != null &&
                                    (appIdInput.isNotBlank() || tokenServerInput.isNotBlank()) &&
                                    hasMediaPermissions
                                ) {
                                    showConfigEditor = false
                                    val bookingDefaultChannel = booking.videoChannelName.ifBlank { "hc_room_${booking.id}" }
                                    val customChannel = channelInput.trim().takeIf { it != bookingDefaultChannel }.orEmpty()
                                    viewModel.saveAgoraConfigAndJoin(
                                        context = context,
                                        appId = appIdInput,
                                        tempToken = tempTokenInput,
                                        channelOverride = customChannel,
                                        uidOverride = uidInput.toIntOrNull(),
                                        tokenServerUrl = tokenServerInput,
                                        booking = booking,
                                        localSurface = localSurface,
                                        remoteSurface = remoteSurface
                                    )
                                }
                            },
                            enabled = (appIdInput.isNotBlank() || tokenServerInput.isNotBlank()) && booking != null,
                            modifier = Modifier
                                .weight(1.4f)
                                .testTag("agora_save_join_button")
                        ) {
                            Text("Save & Join Call")
                        }
                    }
                }
            }
        } else {
            when (val s = callState) {
                AgoraCallState.FetchingToken, AgoraCallState.Connecting -> {
                    Column(
                        modifier = Modifier.align(Alignment.Center),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CircularProgressIndicator(color = Color(0xFF77D8B8))
                        Text(
                            text = if (s == AgoraCallState.FetchingToken) {
                                "Preparing secure Agora video room..."
                            } else {
                                "Connecting live camera & audio..."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 24.dp)
                        )
                    }
                }
                is AgoraCallState.WaitingForDoctor -> {
                    Surface(
                        color = Color(0xCC152024),
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, Color(0xFF2E4247)),
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(24.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            CircularProgressIndicator(
                                color = Color(0xFF77D8B8),
                                modifier = Modifier.size(28.dp),
                                strokeWidth = 2.5.dp
                            )
                            Text(
                                text = "Waiting for Remote Participant",
                                style = MaterialTheme.typography.titleSmall,
                                color = Color.White
                            )
                            Text(
                                text = "Join channel '${s.channelName}' from the Doctor Partner App or a second device / Agora Web Demo with a different UID.",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFFB4C7C0),
                                textAlign = TextAlign.Center
                            )
                            TextButton(onClick = { clipboard.setText(AnnotatedString(s.channelName)) }) {
                                Icon(Icons.Filled.ContentCopy, null, Modifier.size(16.dp), tint = Color(0xFF77D8B8))
                                Spacer(Modifier.width(6.dp))
                                Text("Copy Channel Name", color = Color(0xFF77D8B8))
                            }
                        }
                    }
                }
                is AgoraCallState.Connected -> {
                    if (s.remoteVideoMuted) {
                        Surface(
                            color = Color(0xCC152024),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .align(Alignment.Center)
                                .padding(24.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    Icons.Filled.VideocamOff,
                                    contentDescription = "Remote video muted",
                                    tint = Color(0xFF77D8B8),
                                    modifier = Modifier.size(32.dp)
                                )
                                Text(
                                    text = "Remote Camera Paused",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = Color.White
                                )
                                Text(
                                    text = "Audio active · Remote UID ${s.remoteUid}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color(0xFFB4C7C0)
                                )
                            }
                        }
                    }
                }
                is AgoraCallState.Failed -> {
                    Surface(
                        color = Color(0xEE1B2A2E),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(24.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                text = "Unable to Connect Video Call",
                                style = MaterialTheme.typography.titleMedium,
                                color = Color.White
                            )
                            Text(
                                text = s.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFFFFB4AB),
                                textAlign = TextAlign.Center
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                if (booking != null && hasMediaPermissions) {
                                    Button(onClick = {
                                        viewModel.joinVideoConsultation(context, booking, localSurface, remoteSurface)
                                    }) {
                                        Icon(Icons.Filled.Refresh, null, Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Retry")
                                    }
                                }
                                OutlinedButton(onClick = { showConfigEditor = true }) {
                                    Text("Setup", color = Color.White)
                                }
                            }
                        }
                    }
                }
                else -> {
                    if (!hasMediaPermissions) {
                        Surface(
                            color = Color(0xEE1B2A2E),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .align(Alignment.Center)
                                .padding(24.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Text(
                                    text = "Camera & Microphone Access Required",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = Color.White
                                )
                                Text(
                                    text = "Grant camera and audio permissions to join your 1-to-1 video consultation.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color(0xFFB4C7C0),
                                    textAlign = TextAlign.Center
                                )
                                Button(onClick = {
                                    mediaPermissionLauncher.launch(
                                        arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)
                                    )
                                }) {
                                    Text("Grant Permissions")
                                }
                            }
                        }
                    }
                }
            }
        }

        // Bottom Agora Call Control Dock
        Surface(
            color = Color(0xDD152024),
            shape = RoundedCornerShape(24.dp),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(horizontal = 16.dp, vertical = 20.dp)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = { viewModel.toggleMic() },
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(if (micMuted) Color(0xFF93000A) else Color(0xFF26383D))
                        .testTag("agora_mute_button")
                ) {
                    Icon(
                        imageVector = if (micMuted) Icons.Filled.MicOff else Icons.Filled.Mic,
                        contentDescription = if (micMuted) "Unmute microphone" else "Mute microphone",
                        tint = Color.White
                    )
                }

                IconButton(
                    onClick = { viewModel.toggleCamera() },
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(if (!cameraEnabled) Color(0xFF93000A) else Color(0xFF26383D))
                        .testTag("agora_camera_button")
                ) {
                    Icon(
                        imageVector = if (cameraEnabled) Icons.Filled.Videocam else Icons.Filled.VideocamOff,
                        contentDescription = if (cameraEnabled) "Turn camera off" else "Turn camera on",
                        tint = Color.White
                    )
                }

                IconButton(
                    onClick = { viewModel.switchCamera() },
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF26383D))
                        .testTag("agora_switch_camera_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Cameraswitch,
                        contentDescription = "Switch front or rear camera",
                        tint = Color.White
                    )
                }

                IconButton(
                    onClick = { viewModel.toggleSpeakerphone() },
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(if (speakerEnabled) Color(0xFF26383D) else Color(0xFF475569))
                        .testTag("agora_speaker_button")
                ) {
                    Icon(
                        imageVector = if (speakerEnabled) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeOff,
                        contentDescription = if (speakerEnabled) "Switch to earpiece" else "Enable speakerphone",
                        tint = Color.White
                    )
                }

                IconButton(
                    onClick = {
                        viewModel.endVideoCall()
                        onExitCall()
                    },
                    modifier = Modifier
                        .size(52.dp)
                        .clip(CircleShape)
                        .background(Color(0xFFDC2626))
                        .testTag("agora_end_call_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.CallEnd,
                        contentDescription = "Leave video call",
                        tint = Color.White
                    )
                }
            }
        }
    }
}

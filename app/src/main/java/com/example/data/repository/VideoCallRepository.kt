package com.example.data.repository

import android.content.Context
import android.util.Log
import android.view.SurfaceView
import com.example.BuildConfig
import com.example.data.local.AgoraPreferences
import com.example.data.local.AgoraSavedConfig
import com.example.data.local.AgoraTokenInspector
import com.example.data.model.AgoraCallCredentials
import com.example.data.model.AgoraCallState
import com.example.data.model.Booking
import com.google.firebase.Firebase
import com.google.firebase.functions.functions
import io.agora.rtc2.ChannelMediaOptions
import io.agora.rtc2.Constants
import io.agora.rtc2.IRtcEngineEventHandler
import io.agora.rtc2.RtcEngine
import io.agora.rtc2.RtcEngineConfig
import io.agora.rtc2.video.VideoCanvas
import io.agora.rtc2.video.VideoEncoderConfiguration
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

interface RtcEngineInterface {
    fun enableVideo(): Int
    fun enableAudio(): Int
    fun setVideoEncoderConfiguration(config: VideoEncoderConfiguration): Int
    fun setAudioProfile(profile: Int): Int
    fun setAudioScenario(scenario: Int): Int
    fun setEnableSpeakerphone(enabled: Boolean): Int
    fun setupLocalVideo(canvas: VideoCanvas): Int
    fun setupRemoteVideo(canvas: VideoCanvas): Int
    fun startPreview(): Int
    fun stopPreview(): Int
    fun joinChannel(token: String?, channelName: String, uid: Int, options: ChannelMediaOptions): Int
    fun leaveChannel(): Int
    fun renewToken(token: String): Int
    fun muteLocalAudioStream(muted: Boolean): Int
    fun enableLocalVideo(enabled: Boolean): Int
    fun switchCamera(): Int
    fun destroy()
}

class RtcEngineAdapter(private val engine: RtcEngine) : RtcEngineInterface {
    override fun enableVideo() = engine.enableVideo()
    override fun enableAudio() = engine.enableAudio()
    override fun setVideoEncoderConfiguration(config: VideoEncoderConfiguration) =
        engine.setVideoEncoderConfiguration(config)
    override fun setAudioProfile(profile: Int) = engine.setAudioProfile(profile)
    override fun setAudioScenario(scenario: Int) = engine.setAudioScenario(scenario)
    override fun setEnableSpeakerphone(enabled: Boolean) = engine.setEnableSpeakerphone(enabled)
    override fun setupLocalVideo(canvas: VideoCanvas) = engine.setupLocalVideo(canvas)
    override fun setupRemoteVideo(canvas: VideoCanvas) = engine.setupRemoteVideo(canvas)
    override fun startPreview() = engine.startPreview()
    override fun stopPreview() = engine.stopPreview()
    override fun joinChannel(
        token: String?,
        channelName: String,
        uid: Int,
        options: ChannelMediaOptions
    ) = engine.joinChannel(token, channelName, uid, options)
    override fun leaveChannel() = engine.leaveChannel()
    override fun renewToken(token: String) = engine.renewToken(token)
    override fun muteLocalAudioStream(muted: Boolean) = engine.muteLocalAudioStream(muted)
    override fun enableLocalVideo(enabled: Boolean) = engine.enableLocalVideo(enabled)
    override fun switchCamera() = engine.switchCamera()
    override fun destroy() {
        RtcEngine.destroy()
    }
}

class VideoCallRepository(
    private val agoraPreferences: AgoraPreferences? = null,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val engineFactory: (Context?, String, IRtcEngineEventHandler) -> RtcEngineInterface = { ctx, appId, handler ->
        val config = RtcEngineConfig().apply {
            mContext = ctx?.applicationContext
            mAppId = appId
            mEventHandler = handler
            mChannelProfile = Constants.CHANNEL_PROFILE_COMMUNICATION
        }
        RtcEngineAdapter(RtcEngine.create(config))
    },
    private val cloudTokenFetcher: (suspend (String) -> AgoraCallCredentials)? = null,
    private val tokenServerUrlProvider: () -> String = { BuildConfig.AGORA_TOKEN_SERVER_URL }
) {
    private val _callState = MutableStateFlow<AgoraCallState>(AgoraCallState.Idle)
    val callState: StateFlow<AgoraCallState> = _callState.asStateFlow()

    private val _micMuted = MutableStateFlow(false)
    val micMuted: StateFlow<Boolean> = _micMuted.asStateFlow()

    private val _cameraEnabled = MutableStateFlow(true)
    val cameraEnabled: StateFlow<Boolean> = _cameraEnabled.asStateFlow()

    private val _speakerEnabled = MutableStateFlow(true)
    val speakerEnabled: StateFlow<Boolean> = _speakerEnabled.asStateFlow()

    private var rtcEngine: RtcEngineInterface? = null
    private var activeEventHandler: IRtcEngineEventHandler? = null
    private var tokenRenewalJob: Job? = null
    private val sessionScope = CoroutineScope(SupervisorJob() + ioDispatcher)

    private var remoteUidConnected: Int? = null
    private var remoteVideoMuted: Boolean = false
    private var localJoinedUid: Int = 0
    private var remoteSurfaceView: SurfaceView? = null
    private var activeBookingId: String = ""
    private var activeChannelName: String = ""
    private var activeAppId: String = ""
    private var activeTokenServerUrl: String = ""

    internal fun currentEventHandlerForTest(): IRtcEngineEventHandler? = activeEventHandler

    suspend fun joinConsultation(
        context: Context?,
        booking: Booking,
        localSurface: SurfaceView?,
        remoteSurface: SurfaceView?
    ) {
        if (!booking.canJoinVideoCall) {
            _callState.value = AgoraCallState.Failed(
                "Video consultation is only available for ACCEPTED ONLINE bookings."
            )
            return
        }

        val fallbackChannel = booking.videoChannelName.ifBlank { "hc_room_${booking.id}" }
        activeBookingId = booking.id
        activeChannelName = fallbackChannel
        _callState.value = AgoraCallState.FetchingToken
        remoteSurfaceView = remoteSurface

        val saved = agoraPreferences?.getEffectiveConfig() ?: AgoraSavedConfig()
        val requestedChannel = saved.channelOverride.ifBlank { fallbackChannel }
        val requestedServerUid = saved.uidOverride ?: 1001
        val effectiveTokenServerUrl = normalizeTokenServerUrl(
            saved.tokenServerUrl.ifBlank { tokenServerUrlProvider() }
        )
        activeTokenServerUrl = effectiveTokenServerUrl

        // 1. Try free HTTP Token Server (if configured) or Firebase Cloud Function token server;
        //    if unavailable, fall back to saved App ID + Temp Token / Testing Mode.
        val cloudCredentials = runCatching {
            resolveServerCredentials(
                bookingId = booking.id,
                channelName = requestedChannel,
                uid = requestedServerUid,
                tokenServerUrl = effectiveTokenServerUrl
            )
        }
            .onFailure { if (it is CancellationException) throw it }
            .getOrNull()

        val sanitizedSavedToken = AgoraTokenInspector.sanitizeToken(saved.tempToken)
        val parsedFallbackToken = if (cloudCredentials == null && sanitizedSavedToken.isNotBlank()) {
            AgoraTokenInspector.parseToken007(sanitizedSavedToken)
        } else {
            null
        }

        val tokenMatchesChannel = parsedFallbackToken == null ||
            parsedFallbackToken.channelName.isBlank() ||
            parsedFallbackToken.channelName == requestedChannel

        if (tokenMatchesChannel && parsedFallbackToken?.isExpired == true) {
            _callState.value = AgoraCallState.NeedsConfig(
                message = "Your saved Agora Temp Token has expired. Generate a fresh Temp Token in Agora Console -> Manage credentials -> Generate Temp Token, or deploy Cloud Functions.",
                channelName = parsedFallbackToken.channelName.ifBlank { requestedChannel },
                hasAppId = parsedFallbackToken.appId.isNotBlank() || saved.appId.isNotBlank()
            )
            return
        }

        val effectiveAppId = (cloudCredentials?.appId?.takeIf {
            it.isNotBlank() && it != "YOUR_AGORA_APP_ID"
        } ?: parsedFallbackToken?.appId?.takeIf {
            it.isNotBlank()
        } ?: saved.appId).trim()

        if (effectiveAppId.isBlank() || effectiveAppId == "YOUR_AGORA_APP_ID") {
            _callState.value = AgoraCallState.NeedsConfig(
                message = "Enter your Agora App ID (and a Console Temp Token matching your Channel & UID if App Certificate is enabled).",
                channelName = requestedChannel,
                hasAppId = false
            )
            return
        }
        activeAppId = effectiveAppId

        val tokenToUse: String? = when {
            cloudCredentials != null && cloudCredentials.token.isNotBlank() -> cloudCredentials.token
            tokenMatchesChannel && sanitizedSavedToken.isNotBlank() -> sanitizedSavedToken
            else -> null
        }

        val channelName = when {
            cloudCredentials != null && cloudCredentials.channelName.isNotBlank() -> cloudCredentials.channelName
            tokenMatchesChannel && parsedFallbackToken != null && parsedFallbackToken.channelName.isNotBlank() -> parsedFallbackToken.channelName
            else -> requestedChannel
        }
        activeChannelName = channelName

        val uidToUse = when {
            cloudCredentials != null && cloudCredentials.token.isNotBlank() -> cloudCredentials.uid
            tokenMatchesChannel && parsedFallbackToken != null -> parsedFallbackToken.rtcUid
            saved.uidOverride != null -> saved.uidOverride
            else -> 0
        }
        localJoinedUid = uidToUse

        _callState.value = AgoraCallState.Connecting
        try {
            destroyEngine()
            remoteSurfaceView = remoteSurface
            activeBookingId = booking.id
            activeChannelName = channelName
            activeAppId = effectiveAppId
            localJoinedUid = uidToUse

            val eventHandler = object : IRtcEngineEventHandler() {
                override fun onJoinChannelSuccess(channel: String?, uid: Int, elapsed: Int) {
                    localJoinedUid = uid
                    if (remoteUidConnected == null) {
                        _callState.value = AgoraCallState.WaitingForDoctor(
                            channelName = channel ?: activeChannelName,
                            localUid = uid
                        )
                    }
                }

                override fun onUserJoined(uid: Int, elapsed: Int) {
                    remoteUidConnected = uid
                    remoteVideoMuted = false
                    remoteSurfaceView?.let { surface ->
                        surface.post {
                            rtcEngine?.setupRemoteVideo(
                                VideoCanvas(surface, VideoCanvas.RENDER_MODE_HIDDEN, uid)
                            )
                        }
                    }
                    _callState.value = AgoraCallState.Connected(
                        remoteUid = uid,
                        channelName = activeChannelName,
                        localUid = localJoinedUid,
                        remoteVideoMuted = false
                    )
                }

                override fun onUserMuteVideo(uid: Int, muted: Boolean) {
                    if (remoteUidConnected == uid) {
                        remoteVideoMuted = muted
                        _callState.value = AgoraCallState.Connected(
                            remoteUid = uid,
                            channelName = activeChannelName,
                            localUid = localJoinedUid,
                            remoteVideoMuted = muted
                        )
                    }
                }

                override fun onRemoteVideoStateChanged(uid: Int, state: Int, reason: Int, elapsed: Int) {
                    if (remoteUidConnected == uid) {
                        val mutedNow = state == Constants.REMOTE_VIDEO_STATE_STOPPED ||
                            state == Constants.REMOTE_VIDEO_STATE_FAILED
                        if (mutedNow != remoteVideoMuted) {
                            remoteVideoMuted = mutedNow
                            _callState.value = AgoraCallState.Connected(
                                remoteUid = uid,
                                channelName = activeChannelName,
                                localUid = localJoinedUid,
                                remoteVideoMuted = mutedNow
                            )
                        }
                    }
                }

                override fun onUserOffline(uid: Int, reason: Int) {
                    if (remoteUidConnected == uid) {
                        remoteUidConnected = null
                        remoteVideoMuted = false
                        remoteSurfaceView?.let { surface ->
                            surface.post {
                                rtcEngine?.setupRemoteVideo(
                                    VideoCanvas(null, VideoCanvas.RENDER_MODE_HIDDEN, uid)
                                )
                            }
                        } ?: rtcEngine?.setupRemoteVideo(
                            VideoCanvas(null, VideoCanvas.RENDER_MODE_HIDDEN, uid)
                        )
                        _callState.value = AgoraCallState.WaitingForDoctor(
                            channelName = activeChannelName,
                            localUid = localJoinedUid
                        )
                    }
                }

                override fun onTokenPrivilegeWillExpire(token: String?) {
                    logWarn("Token privilege will expire soon; renewing token.")
                    tokenRenewalJob?.cancel()
                    tokenRenewalJob = sessionScope.launch {
                        val renewed = runCatching {
                            resolveServerCredentials(
                                bookingId = activeBookingId,
                                channelName = activeChannelName,
                                uid = if (localJoinedUid > 0) localJoinedUid else 1001,
                                tokenServerUrl = activeTokenServerUrl
                            )
                        }.getOrNull()
                        if (renewed != null && renewed.token.isNotBlank()) {
                            rtcEngine?.renewToken(renewed.token)
                        } else {
                            _callState.value = AgoraCallState.NeedsConfig(
                                message = "Your Agora RTC token is about to expire. Paste a fresh Temp Token for channel '$activeChannelName' (UID $localJoinedUid).",
                                channelName = activeChannelName,
                                hasAppId = activeAppId.isNotBlank()
                            )
                        }
                    }
                }

                override fun onConnectionStateChanged(state: Int, reason: Int) {
                    when (state) {
                        Constants.CONNECTION_STATE_RECONNECTING ->
                            _callState.value = AgoraCallState.Reconnecting
                        Constants.CONNECTION_STATE_FAILED -> {
                            if (reason == Constants.CONNECTION_CHANGED_INVALID_TOKEN ||
                                reason == Constants.CONNECTION_CHANGED_TOKEN_EXPIRED
                            ) {
                                _callState.value = AgoraCallState.NeedsConfig(
                                    message = "Agora rejected the token for channel '$activeChannelName' (UID $localJoinedUid). Generate a matching Temp Token in Agora Console -> Manage credentials -> Generate Temp Token.",
                                    channelName = activeChannelName,
                                    hasAppId = activeAppId.isNotBlank()
                                )
                            } else {
                                _callState.value = AgoraCallState.Failed("Connection lost (code $reason). Tap Retry.")
                            }
                        }
                        Constants.CONNECTION_STATE_CONNECTED -> {
                            val rUid = remoteUidConnected
                            _callState.value = if (rUid != null) {
                                AgoraCallState.Connected(
                                    remoteUid = rUid,
                                    channelName = activeChannelName,
                                    localUid = localJoinedUid,
                                    remoteVideoMuted = remoteVideoMuted
                                )
                            } else {
                                AgoraCallState.WaitingForDoctor(
                                    channelName = activeChannelName,
                                    localUid = localJoinedUid
                                )
                            }
                        }
                    }
                }

                override fun onConnectionLost() {
                    _callState.value = AgoraCallState.Reconnecting
                }

                override fun onError(err: Int) {
                    logError("Agora SDK error code: $err")
                    if (err == Constants.ERR_INVALID_TOKEN || err == Constants.ERR_TOKEN_EXPIRED) {
                        _callState.value = AgoraCallState.NeedsConfig(
                            message = "Agora requires a valid RTC token for channel '$activeChannelName' and UID $localJoinedUid. Paste a Console Temp Token or deploy Cloud Function 'generateAgoraToken'.",
                            channelName = activeChannelName,
                            hasAppId = activeAppId.isNotBlank()
                        )
                    } else if (err == Constants.ERR_INVALID_APP_ID) {
                        _callState.value = AgoraCallState.NeedsConfig(
                            message = "Invalid Agora App ID. Make sure you entered the 32-char App ID (not the App Certificate).",
                            channelName = activeChannelName,
                            hasAppId = false
                        )
                    }
                }
            }
            activeEventHandler = eventHandler

            // Register handler via RtcEngineConfig BEFORE joining channel
            val engine = engineFactory(context, effectiveAppId, eventHandler)
            rtcEngine = engine

            engine.enableVideo()
            engine.setVideoEncoderConfiguration(
                VideoEncoderConfiguration().apply {
                    dimensions = VideoEncoderConfiguration.VideoDimensions(640, 360)
                    frameRate = VideoEncoderConfiguration.FRAME_RATE.FRAME_RATE_FPS_24.value
                    bitrate = VideoEncoderConfiguration.STANDARD_BITRATE
                    orientationMode = VideoEncoderConfiguration.ORIENTATION_MODE.ORIENTATION_MODE_ADAPTIVE
                }
            )
            engine.enableAudio()
            engine.setAudioProfile(Constants.AUDIO_PROFILE_DEFAULT)
            engine.setAudioScenario(Constants.AUDIO_SCENARIO_DEFAULT)
            engine.setEnableSpeakerphone(true)
            _speakerEnabled.value = true

            engine.setupLocalVideo(VideoCanvas(localSurface, VideoCanvas.RENDER_MODE_HIDDEN, 0))
            engine.startPreview()

            val options = ChannelMediaOptions().apply {
                channelProfile = Constants.CHANNEL_PROFILE_COMMUNICATION
                clientRoleType = Constants.CLIENT_ROLE_BROADCASTER
                autoSubscribeAudio = true
                autoSubscribeVideo = true
                publishMicrophoneTrack = true
                publishCameraTrack = true
            }

            val joinResult = engine.joinChannel(
                tokenToUse,
                channelName,
                uidToUse,
                options
            )
            if (joinResult != 0) {
                val absErr = kotlin.math.abs(joinResult)
                when (absErr) {
                    Constants.ERR_INVALID_APP_ID -> {
                        _callState.value = AgoraCallState.NeedsConfig(
                            message = "Invalid Agora App ID (error $joinResult). Enter the 32-char App ID from Agora Console.",
                            channelName = activeChannelName,
                            hasAppId = false
                        )
                    }
                    Constants.ERR_INVALID_TOKEN, Constants.ERR_TOKEN_EXPIRED -> {
                        _callState.value = AgoraCallState.NeedsConfig(
                            message = "Agora token rejected for channel '$activeChannelName' (error $joinResult). Generate a matching Temp Token in Agora Console.",
                            channelName = activeChannelName,
                            hasAppId = activeAppId.isNotBlank()
                        )
                    }
                    else -> {
                        _callState.value = AgoraCallState.Failed("Unable to join consultation room (error $joinResult).")
                    }
                }
            }
        } catch (e: Exception) {
            logError("Failed to initialize Agora RtcEngine", e)
            _callState.value = AgoraCallState.Failed(
                e.localizedMessage ?: "Video engine initialization failed."
            )
        }
    }

    private fun normalizeTokenServerUrl(raw: String): String {
        val cleaned = raw.trim().trimEnd('/')
        if (cleaned.isBlank() || cleaned == "YOUR_AGORA_TOKEN_SERVER_URL") return ""
        return if (cleaned.startsWith("http://") || cleaned.startsWith("https://")) cleaned else ""
    }

    private suspend fun resolveServerCredentials(
        bookingId: String,
        channelName: String,
        uid: Int,
        tokenServerUrl: String
    ): AgoraCallCredentials {
        cloudTokenFetcher?.let { return it.invoke(bookingId) }
        if (tokenServerUrl.isNotBlank()) {
            return fetchTokenFromHttpServer(tokenServerUrl, channelName, uid, bookingId)
        }
        return fetchAgoraCredentials(bookingId)
    }

    private suspend fun fetchTokenFromHttpServer(
        baseUrl: String,
        channelName: String,
        uid: Int,
        bookingId: String
    ): AgoraCallCredentials = withContext(ioDispatcher) {
        val endpoint = if (baseUrl.endsWith("/rtcToken") || baseUrl.endsWith("/api/rtc-token")) {
            baseUrl
        } else {
            "$baseUrl/rtcToken"
        }
        val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 8000
            readTimeout = 8000
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
        }
        try {
            val payload = buildString {
                append('{')
                append("\"channelName\":\"").append(escapeJson(channelName)).append("\",")
                append("\"uid\":").append(uid).append(',')
                append("\"role\":\"patient\",")
                append("\"bookingId\":\"").append(escapeJson(bookingId)).append("\"")
                append('}')
            }
            conn.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }

            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val bodyText = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                throw IllegalStateException("Token server HTTP $code: $bodyText")
            }

            val token = extractJsonString(bodyText, "token")
            if (token.isBlank()) {
                throw IllegalStateException("Token server response did not contain a token.")
            }
            val appId = extractJsonString(bodyText, "appId").ifBlank { BuildConfig.AGORA_APP_ID }
            val resolvedChannel = extractJsonString(bodyText, "channelName").ifBlank { channelName }
            val resolvedUid = extractJsonLong(bodyText, "uid")?.toInt() ?: uid
            val expiresAt = extractJsonLong(bodyText, "expiresAt") ?: 0L

            AgoraCallCredentials(
                token = token,
                appId = appId,
                channelName = resolvedChannel,
                uid = resolvedUid,
                expiresAt = expiresAt
            )
        } finally {
            conn.disconnect()
        }
    }

    private fun escapeJson(value: String): String =
        value.replace("\\", "\\\\").replace("\"", "\\\"")

    private fun extractJsonString(json: String, key: String): String {
        val match = Regex("\"${Regex.escape(key)}\"\\s*:\\s*\"((?:\\\\.|[^\"\\\\])*)\"").find(json)
        return match?.groupValues?.getOrNull(1)
            ?.replace("\\\"", "\"")
            ?.replace("\\\\", "\\")
            ?.trim()
            .orEmpty()
    }

    private fun extractJsonLong(json: String, key: String): Long? {
        val match = Regex("\"${Regex.escape(key)}\"\\s*:\\s*(-?\\d+)").find(json)
        return match?.groupValues?.getOrNull(1)?.toLongOrNull()
    }

    private suspend fun fetchAgoraCredentials(bookingId: String): AgoraCallCredentials {
        val result = Firebase.functions
            .getHttpsCallable("generateAgoraToken")
            .call(hashMapOf("bookingId" to bookingId))
            .await()

        @Suppress("UNCHECKED_CAST")
        val data = result.data as? Map<String, Any?>
            ?: throw IllegalStateException("Token server returned an empty response.")

        val token = data["token"] as? String
            ?: throw IllegalStateException("Token server did not return an Agora token.")
        val appId = data["appId"] as? String ?: BuildConfig.AGORA_APP_ID
        val channelName = data["channelName"] as? String
            ?: throw IllegalStateException("Channel name missing in token response.")
        val uid = (data["uid"] as? Number)?.toInt() ?: 1001
        val expiresAt = (data["expiresAt"] as? Number)?.toLong() ?: 0L

        return AgoraCallCredentials(
            token = token,
            appId = appId,
            channelName = channelName,
            uid = uid,
            expiresAt = expiresAt
        )
    }

    fun toggleMic() {
        val next = !_micMuted.value
        _micMuted.value = next
        rtcEngine?.muteLocalAudioStream(next)
    }

    fun toggleCamera() {
        val next = !_cameraEnabled.value
        _cameraEnabled.value = next
        rtcEngine?.enableLocalVideo(next)
    }

    fun toggleSpeakerphone() {
        val next = !_speakerEnabled.value
        _speakerEnabled.value = next
        rtcEngine?.setEnableSpeakerphone(next)
    }

    fun switchCamera() {
        rtcEngine?.switchCamera()
    }

    fun endCall() {
        destroyEngine()
        _callState.value = AgoraCallState.Ended()
    }

    fun resetState() {
        destroyEngine()
        _callState.value = AgoraCallState.Idle
    }

    fun destroyEngine() {
        tokenRenewalJob?.cancel()
        tokenRenewalJob = null
        remoteUidConnected = null
        remoteVideoMuted = false
        remoteSurfaceView = null
        _micMuted.value = false
        _cameraEnabled.value = true
        _speakerEnabled.value = true
        rtcEngine?.let { engine ->
            try {
                engine.stopPreview()
                engine.leaveChannel()
                engine.destroy()
            } catch (_: Exception) {
            }
        }
        rtcEngine = null
        activeEventHandler = null
    }

    private fun logWarn(message: String) {
        try {
            Log.w("AgoraRTC", message)
        } catch (_: RuntimeException) {
            // Pure JVM unit test without Android Log mock
        }
    }

    private fun logError(message: String, throwable: Throwable? = null) {
        try {
            if (throwable != null) {
                Log.e("AgoraRTC", message, throwable)
            } else {
                Log.e("AgoraRTC", message)
            }
        } catch (_: RuntimeException) {
            // Pure JVM unit test without Android Log mock
        }
    }
}

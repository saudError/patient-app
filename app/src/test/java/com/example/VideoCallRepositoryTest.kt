package com.example

import com.example.data.model.AgoraCallCredentials
import com.example.data.model.AgoraCallState
import com.example.data.model.Booking
import com.example.data.repository.RtcEngineInterface
import com.example.data.repository.VideoCallRepository
import io.agora.rtc2.ChannelMediaOptions
import io.agora.rtc2.Constants
import io.agora.rtc2.video.VideoCanvas
import io.agora.rtc2.video.VideoEncoderConfiguration
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class VideoCallRepositoryTest {

    private class FakeRtcEngine : RtcEngineInterface {
        val callOrder = mutableListOf<String>()
        var joinedToken: String? = null
        var joinedChannel: String? = null
        var joinedUid: Int = -1
        var joinedOptions: ChannelMediaOptions? = null
        var renewedToken: String? = null
        var lastMuted: Boolean? = null
        var lastLocalVideoEnabled: Boolean? = null
        var lastSpeakerEnabled: Boolean? = null
        var remoteCanvasUidCleared: Int? = null

        override fun enableVideo(): Int {
            callOrder += "enableVideo"
            return 0
        }

        override fun enableAudio(): Int {
            callOrder += "enableAudio"
            return 0
        }

        override fun setVideoEncoderConfiguration(config: VideoEncoderConfiguration): Int {
            callOrder += "setVideoEncoderConfiguration"
            return 0
        }

        override fun setAudioProfile(profile: Int): Int {
            callOrder += "setAudioProfile"
            return 0
        }

        override fun setAudioScenario(scenario: Int): Int {
            callOrder += "setAudioScenario"
            return 0
        }

        override fun setEnableSpeakerphone(enabled: Boolean): Int {
            callOrder += "setEnableSpeakerphone"
            lastSpeakerEnabled = enabled
            return 0
        }

        override fun setupLocalVideo(canvas: VideoCanvas): Int {
            callOrder += "setupLocalVideo"
            return 0
        }

        override fun setupRemoteVideo(canvas: VideoCanvas): Int {
            callOrder += "setupRemoteVideo"
            if (canvas.view == null) {
                remoteCanvasUidCleared = canvas.uid
            }
            return 0
        }

        override fun startPreview(): Int {
            callOrder += "startPreview"
            return 0
        }

        override fun stopPreview(): Int {
            callOrder += "stopPreview"
            return 0
        }

        override fun joinChannel(
            token: String?,
            channelName: String,
            uid: Int,
            options: ChannelMediaOptions
        ): Int {
            callOrder += "joinChannel"
            joinedToken = token
            joinedChannel = channelName
            joinedUid = uid
            joinedOptions = options
            return 0
        }

        override fun leaveChannel(): Int {
            callOrder += "leaveChannel"
            return 0
        }

        override fun renewToken(token: String): Int {
            callOrder += "renewToken"
            renewedToken = token
            return 0
        }

        override fun muteLocalAudioStream(muted: Boolean): Int {
            lastMuted = muted
            return 0
        }

        override fun enableLocalVideo(enabled: Boolean): Int {
            lastLocalVideoEnabled = enabled
            return 0
        }

        override fun switchCamera(): Int {
            callOrder += "switchCamera"
            return 0
        }

        override fun destroy() {
            callOrder += "destroy"
        }
    }

    @Test
    fun joinConsultation_usesCommunicationProfile_renewsToken_andCleansUpOnLeave() = runTest {
        val fakeEngine = FakeRtcEngine()
        var tokenCallCount = 0

        val repo = VideoCallRepository(
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
            engineFactory = { _, _, _ -> fakeEngine },
            cloudTokenFetcher = { _ ->
                tokenCallCount++
                AgoraCallCredentials(
                    token = if (tokenCallCount == 1) "007initialToken" else "007renewedToken",
                    appId = "0123456789abcdef0123456789abcdef",
                    channelName = "hc_room_bk_test",
                    uid = 1001,
                    expiresAt = 1_900_000_000L
                )
            }
        )

        val booking = Booking(
            id = "bk_test",
            consultationType = "ONLINE",
            status = "ACCEPTED",
            videoChannelName = "hc_room_bk_test"
        )

        repo.joinConsultation(context = null, booking = booking, localSurface = null, remoteSurface = null)

        assertEquals(
            listOf(
                "enableVideo",
                "setVideoEncoderConfiguration",
                "enableAudio",
                "setAudioProfile",
                "setAudioScenario",
                "setEnableSpeakerphone",
                "setupLocalVideo",
                "startPreview",
                "joinChannel"
            ),
            fakeEngine.callOrder
        )
        assertEquals("007initialToken", fakeEngine.joinedToken)
        assertEquals("hc_room_bk_test", fakeEngine.joinedChannel)
        assertEquals(1001, fakeEngine.joinedUid)
        assertEquals(Constants.CHANNEL_PROFILE_COMMUNICATION, fakeEngine.joinedOptions?.channelProfile)
        assertEquals(Constants.CLIENT_ROLE_BROADCASTER, fakeEngine.joinedOptions?.clientRoleType)
        assertEquals(true, fakeEngine.joinedOptions?.publishMicrophoneTrack)
        assertEquals(true, fakeEngine.joinedOptions?.publishCameraTrack)
        assertEquals(true, fakeEngine.lastSpeakerEnabled)

        val handler = repo.currentEventHandlerForTest()!!
        handler.onJoinChannelSuccess("hc_room_bk_test", 1001, 12)
        assertTrue(repo.callState.value is AgoraCallState.WaitingForDoctor)

        handler.onUserJoined(2002, 20)
        assertEquals(AgoraCallState.Connected(2002, "hc_room_bk_test", 1001, false), repo.callState.value)

        handler.onUserMuteVideo(2002, true)
        assertEquals(AgoraCallState.Connected(2002, "hc_room_bk_test", 1001, true), repo.callState.value)

        handler.onTokenPrivilegeWillExpire("007initialToken")
        assertEquals("007renewedToken", fakeEngine.renewedToken)

        handler.onUserOffline(2002, Constants.USER_OFFLINE_QUIT)
        assertEquals(2002, fakeEngine.remoteCanvasUidCleared)
        assertTrue(repo.callState.value is AgoraCallState.WaitingForDoctor)

        repo.toggleMic()
        assertEquals(true, fakeEngine.lastMuted)
        repo.toggleCamera()
        assertEquals(false, fakeEngine.lastLocalVideoEnabled)
        repo.toggleSpeakerphone()
        assertEquals(false, fakeEngine.lastSpeakerEnabled)

        repo.endCall()
        assertTrue(fakeEngine.callOrder.containsAll(listOf("stopPreview", "leaveChannel", "destroy")))
        assertTrue(repo.callState.value is AgoraCallState.Ended)
    }

    @Test
    fun httpTokenServer_fetchesInitialAndRenewedTokens() = runTest {
        val fakeEngine = FakeRtcEngine()
        var requestCount = 0
        val server = com.sun.net.httpserver.HttpServer.create(
            java.net.InetSocketAddress("127.0.0.1", 0),
            0
        )
        server.createContext("/rtcToken") { exchange ->
            requestCount++
            val token = if (requestCount == 1) "007httpInitial" else "007httpRenewed"
            val json = """
                {"token":"$token","appId":"0123456789abcdef0123456789abcdef","channelName":"hc_room_bk_http","uid":1001,"expiresAt":1900000000}
            """.trimIndent().toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, json.size.toLong())
            exchange.responseBody.use { it.write(json) }
        }
        server.start()

        try {
            val baseUrl = "http://127.0.0.1:${server.address.port}"
            val repo = VideoCallRepository(
                ioDispatcher = UnconfinedTestDispatcher(testScheduler),
                engineFactory = { _, _, _ -> fakeEngine },
                tokenServerUrlProvider = { baseUrl }
            )

            val booking = Booking(
                id = "bk_http",
                consultationType = "ONLINE",
                status = "ACCEPTED",
                videoChannelName = "hc_room_bk_http"
            )

            repo.joinConsultation(context = null, booking = booking, localSurface = null, remoteSurface = null)
            assertEquals("007httpInitial", fakeEngine.joinedToken)
            assertEquals("hc_room_bk_http", fakeEngine.joinedChannel)
            assertEquals(1001, fakeEngine.joinedUid)

            repo.currentEventHandlerForTest()!!.onTokenPrivilegeWillExpire("007httpInitial")
            assertEquals("007httpRenewed", fakeEngine.renewedToken)
        } finally {
            server.stop(0)
        }
    }
}

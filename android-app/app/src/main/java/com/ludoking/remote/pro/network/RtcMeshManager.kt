package com.ludoking.remote.pro.network

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioManager
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import org.webrtc.AudioSource
import org.webrtc.AudioTrack
import org.webrtc.Camera1Enumerator
import org.webrtc.Camera2Enumerator
import org.webrtc.CameraVideoCapturer
import org.webrtc.DefaultVideoDecoderFactory
import org.webrtc.DefaultVideoEncoderFactory
import org.webrtc.EglBase
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.RtpTransceiver
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import org.webrtc.SurfaceTextureHelper
import org.webrtc.VideoCapturer
import org.webrtc.VideoSource
import org.webrtc.VideoTrack
import org.webrtc.audio.JavaAudioDeviceModule
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

class RtcMeshManager(
    private val context: Context,
    private val onSignalOut: (toPeerId: String, kind: String, payload: JSONObject) -> Unit
) {
    companion object {
        @Volatile
        private var factoryInitialized = false
    }

    private val rtcExecutor = Executors.newSingleThreadExecutor()

    var eglBase: EglBase? = null
        private set

    private var factory: PeerConnectionFactory? = null
    private var adm: JavaAudioDeviceModule? = null
    private var audioSource: AudioSource? = null
    private var localAudioTrack: AudioTrack? = null
    private var videoSource: VideoSource? = null
    private var videoCapturer: VideoCapturer? = null
    private var surfaceHelper: SurfaceTextureHelper? = null
    private var localVideoTrackObj: VideoTrack? = null

    private var started = false
    private var myPeerId: String = ""
    private var prevAudioMode: Int = AudioManager.MODE_NORMAL
    private var prevSpeaker: Boolean = false

    private val _localVideoTrack = MutableStateFlow<VideoTrack?>(null)
    val localVideoTrack: StateFlow<VideoTrack?> = _localVideoTrack.asStateFlow()

    private val _remoteVideoTracks = MutableStateFlow<Map<String, VideoTrack>>(emptyMap())
    val remoteVideoTracks: StateFlow<Map<String, VideoTrack>> = _remoteVideoTracks.asStateFlow()

    private class PeerSlot(val remoteId: String) {
        var pc: PeerConnection? = null
        var remoteDescSet: Boolean = false
        var offerSent: Boolean = false
        val pendingIce = mutableListOf<IceCandidate>()
    }

    private val peers = ConcurrentHashMap<String, PeerSlot>()

    fun start(
        selfPeerId: String,
        peerIds: List<String>,
        micOn: Boolean,
        camOn: Boolean
    ) {
        rtcExecutor.execute {
            if (started) {
                syncPeersInternal(peerIds)
                return@execute
            }
            started = true
            myPeerId = selfPeerId

            if (!factoryInitialized) {
                PeerConnectionFactory.initialize(
                    PeerConnectionFactory.InitializationOptions.builder(context.applicationContext)
                        .createInitializationOptions()
                )
                factoryInitialized = true
            }

            val egl = EglBase.create()
            eglBase = egl

            val audioAdm = JavaAudioDeviceModule.builder(context.applicationContext)
                .setUseHardwareAcousticEchoCanceler(true)
                .setUseHardwareNoiseSuppressor(true)
                .createAudioDeviceModule()
            adm = audioAdm

            val pcf = PeerConnectionFactory.builder()
                .setAudioDeviceModule(audioAdm)
                .setVideoEncoderFactory(DefaultVideoEncoderFactory(egl.eglBaseContext, true, true))
                .setVideoDecoderFactory(DefaultVideoDecoderFactory(egl.eglBaseContext))
                .createPeerConnectionFactory()
            factory = pcf

            configureSpeakerphone(active = true)

            val hasMic = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
            val hasCam = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED

            if (hasMic) {
                try {
                    val aSrc = pcf.createAudioSource(MediaConstraints())
                    val aTrk = pcf.createAudioTrack("ludo_audio", aSrc)
                    aTrk.setEnabled(micOn)
                    audioSource = aSrc
                    localAudioTrack = aTrk
                } catch (_: Throwable) {
                }
            }

            if (hasCam) {
                try {
                    val capturer = createCameraCapturer(preferFront = true)
                    if (capturer != null) {
                        val helper = SurfaceTextureHelper.create("LudoCaptureThread", egl.eglBaseContext)
                        val vSrc = pcf.createVideoSource(capturer.isScreencast)
                        capturer.initialize(helper, context.applicationContext, vSrc.capturerObserver)
                        if (camOn) {
                            capturer.startCapture(480, 360, 18)
                        }
                        val vTrk = pcf.createVideoTrack("ludo_video", vSrc)
                        vTrk.setEnabled(camOn)
                        videoCapturer = capturer
                        surfaceHelper = helper
                        videoSource = vSrc
                        localVideoTrackObj = vTrk
                        _localVideoTrack.value = vTrk
                    }
                } catch (_: Throwable) {
                }
            }

            syncPeersInternal(peerIds)
        }
    }

    fun syncPeers(peerIds: List<String>) {
        rtcExecutor.execute {
            if (!started) return@execute
            syncPeersInternal(peerIds)
        }
    }

    private fun syncPeersInternal(peerIds: List<String>) {
        val targetRemotes = peerIds.filter { it.isNotEmpty() && it != myPeerId }.toSet()

        // Close departed peers
        for (existingId in peers.keys.toList()) {
            if (!targetRemotes.contains(existingId)) {
                peers.remove(existingId)?.pc?.close()
                _remoteVideoTracks.value = _remoteVideoTracks.value - existingId
            }
        }

        // Create connections to new peers
        for (remoteId in targetRemotes) {
            val slot = peers[remoteId] ?: createPeerSlot(remoteId)
            if (myPeerId < remoteId && !slot.offerSent && slot.pc != null) {
                slot.offerSent = true
                createAndSendOffer(slot)
            }
        }
    }

    private fun createPeerSlot(remoteId: String): PeerSlot {
        val slot = PeerSlot(remoteId)
        val iceServers = listOf(
            PeerConnection.IceServer.builder("stun:stun.l.google.com:19302").createIceServer(),
            PeerConnection.IceServer.builder("stun:stun1.l.google.com:19302").createIceServer(),
            PeerConnection.IceServer.builder("stun:stun2.l.google.com:19302").createIceServer()
        )
        val rtcConfig = PeerConnection.RTCConfiguration(iceServers).apply {
            sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
            continualGatheringPolicy = PeerConnection.ContinualGatheringPolicy.GATHER_CONTINUALLY
        }

        val pc = factory?.createPeerConnection(rtcConfig, object : PeerConnection.Observer {
            override fun onIceCandidate(candidate: IceCandidate?) {
                if (candidate == null) return
                val p = JSONObject()
                    .put("sdpMid", candidate.sdpMid)
                    .put("sdpMLineIndex", candidate.sdpMLineIndex)
                    .put("sdp", candidate.sdp)
                onSignalOut(remoteId, "ice", p)
            }

            override fun onTrack(transceiver: RtpTransceiver?) {
                val track = transceiver?.receiver?.track()
                if (track is VideoTrack) {
                    _remoteVideoTracks.value = _remoteVideoTracks.value + (remoteId to track)
                }
            }

            override fun onSignalingChange(newState: PeerConnection.SignalingState?) {}
            override fun onIceConnectionChange(newState: PeerConnection.IceConnectionState?) {}
            override fun onIceConnectionReceivingChange(receiving: Boolean) {}
            override fun onIceGatheringChange(newState: PeerConnection.IceGatheringState?) {}
            override fun onIceCandidatesRemoved(candidates: Array<out IceCandidate>?) {}
            override fun onAddStream(stream: org.webrtc.MediaStream?) {}
            override fun onRemoveStream(stream: org.webrtc.MediaStream?) {}
            override fun onDataChannel(dc: org.webrtc.DataChannel?) {}
            override fun onRenegotiationNeeded() {}
            override fun onAddTrack(receiver: org.webrtc.RtpReceiver?, mediaStreams: Array<out org.webrtc.MediaStream>?) {
                val track = receiver?.track()
                if (track is VideoTrack) {
                    _remoteVideoTracks.value = _remoteVideoTracks.value + (remoteId to track)
                }
            }
        })

        slot.pc = pc
        localAudioTrack?.let { pc?.addTrack(it, listOf("ludo_stream")) }
        localVideoTrackObj?.let { pc?.addTrack(it, listOf("ludo_stream")) }
        peers[remoteId] = slot
        return slot
    }

    private fun createAndSendOffer(slot: PeerSlot) {
        val pc = slot.pc ?: return
        val constraints = MediaConstraints().apply {
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveAudio", "true"))
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveVideo", "true"))
        }
        pc.createOffer(object : SimpleSdpObserver() {
            override fun onCreateSuccess(sdp: SessionDescription?) {
                if (sdp == null) return
                pc.setLocalDescription(object : SimpleSdpObserver() {
                    override fun onSetSuccess() {
                        val payload = JSONObject().put("sdp", sdp.description)
                        onSignalOut(slot.remoteId, "offer", payload)
                    }
                }, sdp)
            }
        }, constraints)
    }

    fun handleSignal(fromPeerId: String, kind: String, payload: JSONObject) {
        rtcExecutor.execute {
            if (!started || fromPeerId == myPeerId) return@execute
            val slot = peers[fromPeerId] ?: createPeerSlot(fromPeerId)
            val pc = slot.pc ?: return@execute

            when (kind) {
                "offer" -> {
                    val sdpStr = payload.optString("sdp", "")
                    if (sdpStr.isEmpty()) return@execute
                    val offer = SessionDescription(SessionDescription.Type.OFFER, sdpStr)
                    pc.setRemoteDescription(object : SimpleSdpObserver() {
                        override fun onSetSuccess() {
                            slot.remoteDescSet = true
                            drainCandidates(slot)
                            val constraints = MediaConstraints().apply {
                                mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveAudio", "true"))
                                mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveVideo", "true"))
                            }
                            pc.createAnswer(object : SimpleSdpObserver() {
                                override fun onCreateSuccess(ans: SessionDescription?) {
                                    if (ans == null) return
                                    pc.setLocalDescription(object : SimpleSdpObserver() {
                                        override fun onSetSuccess() {
                                            onSignalOut(fromPeerId, "answer", JSONObject().put("sdp", ans.description))
                                        }
                                    }, ans)
                                }
                            }, constraints)
                        }
                    }, offer)
                }
                "answer" -> {
                    val sdpStr = payload.optString("sdp", "")
                    if (sdpStr.isEmpty()) return@execute
                    val answer = SessionDescription(SessionDescription.Type.ANSWER, sdpStr)
                    pc.setRemoteDescription(object : SimpleSdpObserver() {
                        override fun onSetSuccess() {
                            slot.remoteDescSet = true
                            drainCandidates(slot)
                        }
                    }, answer)
                }
                "ice" -> {
                    val mid = payload.optString("sdpMid", "")
                    val mLine = payload.optInt("sdpMLineIndex", 0)
                    val sdp = payload.optString("sdp", "")
                    if (sdp.isEmpty()) return@execute
                    val cand = IceCandidate(mid, mLine, sdp)
                    if (slot.remoteDescSet) {
                        pc.addIceCandidate(cand)
                    } else {
                        slot.pendingIce.add(cand)
                    }
                }
            }
        }
    }

    private fun drainCandidates(slot: PeerSlot) {
        val pc = slot.pc ?: return
        val iter = slot.pendingIce.iterator()
        while (iter.hasNext()) {
            pc.addIceCandidate(iter.next())
            iter.remove()
        }
    }

    fun setMicEnabled(enabled: Boolean) {
        rtcExecutor.execute {
            localAudioTrack?.setEnabled(enabled)
        }
    }

    fun setCamEnabled(enabled: Boolean) {
        rtcExecutor.execute {
            localVideoTrackObj?.setEnabled(enabled)
            try {
                if (enabled) {
                    videoCapturer?.startCapture(480, 360, 18)
                } else {
                    videoCapturer?.stopCapture()
                }
            } catch (_: Throwable) {
            }
        }
    }

    fun flipCamera() {
        rtcExecutor.execute {
            (videoCapturer as? CameraVideoCapturer)?.switchCamera(null)
        }
    }

    private fun createCameraCapturer(preferFront: Boolean): VideoCapturer? {
        val enumerator = if (Camera2Enumerator.isSupported(context)) {
            Camera2Enumerator(context)
        } else {
            Camera1Enumerator(false)
        }
        val names = enumerator.deviceNames
        val chosen = names.firstOrNull {
            if (preferFront) enumerator.isFrontFacing(it) else enumerator.isBackFacing(it)
        } ?: names.firstOrNull() ?: return null
        return enumerator.createCapturer(chosen, null)
    }

    private fun configureSpeakerphone(active: Boolean) {
        try {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
            if (active) {
                prevAudioMode = am.mode
                prevSpeaker = am.isSpeakerphoneOn
                am.mode = AudioManager.MODE_IN_COMMUNICATION
                am.isSpeakerphoneOn = true
            } else {
                am.isSpeakerphoneOn = prevSpeaker
                am.mode = prevAudioMode
            }
        } catch (_: Throwable) {
        }
    }

    fun stop() {
        rtcExecutor.execute {
            if (!started) return@execute
            started = false
            peers.values.forEach { slot ->
                try { slot.pc?.close() } catch (_: Throwable) {}
            }
            peers.clear()
            _remoteVideoTracks.value = emptyMap()
            _localVideoTrack.value = null

            try { videoCapturer?.stopCapture() } catch (_: Throwable) {}
            try { videoCapturer?.dispose() } catch (_: Throwable) {}
            videoCapturer = null
            try { surfaceHelper?.dispose() } catch (_: Throwable) {}
            surfaceHelper = null
            try { localVideoTrackObj?.dispose() } catch (_: Throwable) {}
            localVideoTrackObj = null
            try { videoSource?.dispose() } catch (_: Throwable) {}
            videoSource = null
            try { localAudioTrack?.dispose() } catch (_: Throwable) {}
            localAudioTrack = null
            try { audioSource?.dispose() } catch (_: Throwable) {}
            audioSource = null
            try { adm?.release() } catch (_: Throwable) {}
            adm = null
            try { factory?.dispose() } catch (_: Throwable) {}
            factory = null
            try { eglBase?.release() } catch (_: Throwable) {}
            eglBase = null

            configureSpeakerphone(active = false)
        }
    }

    private open class SimpleSdpObserver : SdpObserver {
        override fun onCreateSuccess(sdp: SessionDescription?) {}
        override fun onSetSuccess() {}
        override fun onCreateFailure(error: String?) {}
        override fun onSetFailure(error: String?) {}
    }
}

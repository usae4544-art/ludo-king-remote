package com.ludoking.remote.pro.network

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioManager
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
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
import org.webrtc.MediaStreamTrack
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
    private var isCapturingVideo = false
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
        var needsRenegotiate: Boolean = false
        val pendingIce = mutableListOf<IceCandidate>()
    }

    private data class QueuedSignal(val fromPeerId: String, val kind: String, val payload: JSONObject)

    private val peers = ConcurrentHashMap<String, PeerSlot>()
    private val preStartSignals = mutableListOf<QueuedSignal>()

    fun start(
        selfPeerId: String,
        peerIds: List<String>,
        micOn: Boolean,
        camOn: Boolean
    ) {
        rtcExecutor.execute {
            myPeerId = selfPeerId
            if (started) {
                val tracksAdded = ensureLocalMediaInitializedLocked(micOn, camOn)
                syncPeersInternal(peerIds)
                if (tracksAdded) {
                    peers.values.forEach { slot ->
                        val pc = slot.pc ?: return@forEach
                        localAudioTrack?.let { attachOrReplaceTrack(pc, it, MediaStreamTrack.MediaType.MEDIA_TYPE_AUDIO) }
                        localVideoTrackObj?.let { attachOrReplaceTrack(pc, it, MediaStreamTrack.MediaType.MEDIA_TYPE_VIDEO) }
                        if (slot.offerSent || slot.remoteDescSet) {
                            if (pc.signalingState() == PeerConnection.SignalingState.STABLE) {
                                createAndSendOffer(slot)
                            } else {
                                slot.needsRenegotiate = true
                            }
                        }
                    }
                }
                drainPreStartSignals()
                return@execute
            }
            started = true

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
            ensureLocalMediaInitializedLocked(micOn, camOn)

            syncPeersInternal(peerIds)
            drainPreStartSignals()
        }
    }

    private fun ensureLocalMediaInitializedLocked(micOn: Boolean, camOn: Boolean): Boolean {
        val pcf = factory ?: return false
        val egl = eglBase ?: return false
        var addedAny = false

        val hasMic = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        val hasCam = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED

        if (hasMic && localAudioTrack == null) {
            try {
                val aSrc = pcf.createAudioSource(MediaConstraints())
                val aTrk = pcf.createAudioTrack("ludo_audio", aSrc)
                aTrk.setEnabled(micOn)
                audioSource = aSrc
                localAudioTrack = aTrk
                addedAny = true
            } catch (_: Throwable) {
            }
        } else {
            localAudioTrack?.setEnabled(micOn)
        }

        if (hasCam && localVideoTrackObj == null) {
            try {
                val capturer = createCameraCapturer(preferFront = true)
                if (capturer != null) {
                    val helper = SurfaceTextureHelper.create("LudoCaptureThread", egl.eglBaseContext)
                    val vSrc = pcf.createVideoSource(capturer.isScreencast)
                    capturer.initialize(helper, context.applicationContext, vSrc.capturerObserver)
                    if (camOn) {
                        capturer.startCapture(480, 360, 18)
                        isCapturingVideo = true
                    }
                    val vTrk = pcf.createVideoTrack("ludo_video", vSrc)
                    vTrk.setEnabled(camOn)
                    videoCapturer = capturer
                    surfaceHelper = helper
                    videoSource = vSrc
                    localVideoTrackObj = vTrk
                    _localVideoTrack.value = vTrk
                    addedAny = true
                }
            } catch (_: Throwable) {
            }
        } else {
            localVideoTrackObj?.setEnabled(camOn)
            if (camOn && !isCapturingVideo && videoCapturer != null) {
                try {
                    videoCapturer?.startCapture(480, 360, 18)
                    isCapturingVideo = true
                } catch (_: Throwable) {
                }
            }
        }

        return addedAny
    }

    private fun attachOrReplaceTrack(
        pc: PeerConnection,
        track: MediaStreamTrack,
        mediaType: MediaStreamTrack.MediaType
    ) {
        try {
            val existingTx = pc.transceivers.firstOrNull { !it.isStopped && it.mediaType == mediaType }
            if (existingTx != null) {
                existingTx.sender.setTrack(track, false)
                existingTx.setDirection(RtpTransceiver.RtpTransceiverDirection.SEND_RECV)
            } else {
                pc.addTrack(track, listOf("ludo_stream"))
            }
        } catch (_: Throwable) {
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
                _remoteVideoTracks.update { it - existingId }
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
            PeerConnection.IceServer.builder("stun:stun2.l.google.com:19302").createIceServer(),
            PeerConnection.IceServer.builder("stun:stun3.l.google.com:19302").createIceServer(),
            PeerConnection.IceServer.builder("stun:stun4.l.google.com:19302").createIceServer(),
            PeerConnection.IceServer.builder("stun:stun.cloudflare.com:3478").createIceServer()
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
                    _remoteVideoTracks.update { it + (remoteId to track) }
                }
            }

            override fun onSignalingChange(newState: PeerConnection.SignalingState?) {
                if (newState == PeerConnection.SignalingState.STABLE) {
                    rtcExecutor.execute {
                        if (slot.needsRenegotiate && started) {
                            slot.needsRenegotiate = false
                            createAndSendOffer(slot)
                        }
                    }
                }
            }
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
                    _remoteVideoTracks.update { it + (remoteId to track) }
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
            if (fromPeerId == myPeerId || fromPeerId.isEmpty()) return@execute
            if (!started) {
                if (preStartSignals.size < 80) {
                    preStartSignals.add(QueuedSignal(fromPeerId, kind, payload))
                }
                return@execute
            }
            handleSignalInternal(fromPeerId, kind, payload)
        }
    }

    private fun drainPreStartSignals() {
        if (preStartSignals.isEmpty()) return
        val copy = preStartSignals.toList()
        preStartSignals.clear()
        for (q in copy) {
            if (q.fromPeerId != myPeerId) {
                handleSignalInternal(q.fromPeerId, q.kind, q.payload)
            }
        }
    }

    private fun handleSignalInternal(fromPeerId: String, kind: String, payload: JSONObject) {
        val slot = peers[fromPeerId] ?: createPeerSlot(fromPeerId)
        val pc = slot.pc ?: return

        when (kind) {
            "offer" -> {
                val sdpStr = payload.optString("sdp", "")
                if (sdpStr.isEmpty()) return
                if (pc.signalingState() != PeerConnection.SignalingState.STABLE && myPeerId < fromPeerId) {
                    return
                }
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
                if (sdpStr.isEmpty()) return
                if (pc.signalingState() != PeerConnection.SignalingState.HAVE_LOCAL_OFFER) return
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
                if (sdp.isEmpty()) return
                val cand = IceCandidate(mid, mLine, sdp)
                if (slot.remoteDescSet) {
                    pc.addIceCandidate(cand)
                } else {
                    slot.pendingIce.add(cand)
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
                if (enabled && !isCapturingVideo) {
                    videoCapturer?.startCapture(480, 360, 18)
                    isCapturingVideo = true
                } else if (!enabled && isCapturingVideo) {
                    videoCapturer?.stopCapture()
                    isCapturingVideo = false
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
            isCapturingVideo = false
            preStartSignals.clear()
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

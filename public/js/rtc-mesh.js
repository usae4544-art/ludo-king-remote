export const DEFAULT_ICE_SERVERS = [
  { urls: 'stun:stun.l.google.com:19302' },
  { urls: 'stun:stun1.l.google.com:19302' },
  { urls: 'stun:stun2.l.google.com:19302' },
  { urls: 'stun:stun3.l.google.com:19302' },
  { urls: 'stun:stun4.l.google.com:19302' },
  { urls: 'stun:stun.cloudflare.com:3478' },
];

const AUDIO_CONSTRAINTS = {
  echoCancellation: true,
  noiseSuppression: true,
  autoGainControl: true,
};

function buildVideoConstraints(facingMode) {
  return {
    facingMode: { ideal: facingMode || 'user' },
    width: { ideal: 480 },
    height: { ideal: 360 },
    frameRate: { ideal: 18, max: 24 },
  };
}

/**
 * WebRTC multi-peer mesh manager interoperable with Android's RtcMeshManager.kt.
 * Uses identical RTC_SIGNAL ('offer' | 'answer' | 'ice') payloads over HiveMQ/EMQX/LAN.
 */
export class WebRtcMeshManager {
  constructor(options = {}) {
    this.onSignalOut = options.onSignalOut || (() => {});
    this.onRemoteStream = options.onRemoteStream || (() => {});
    this.onLocalStream = options.onLocalStream || (() => {});
    this.onMediaStatus = options.onMediaStatus || (() => {});
    this.onAudioBlockedChange = options.onAudioBlockedChange || (() => {});

    this.started = false;
    this.selfPeerId = '';
    this.facingMode = 'user';
    this.micWanted = true;
    this.camWanted = true;
    this.hasMic = false;
    this.hasCam = false;

    this.localAudioTrack = null;
    this.localVideoTrack = null;
    this.localStream = null;

    this.peers = new Map();
    this.earlySignals = [];
    this.remoteStreams = new Map();
    this.audioSinks = new Map();
    this.audioSinkRoot = null;
    this.audioBlocked = false;
    this.acquiringPromise = null;
  }

  setAudioSinkRoot(el) {
    this.audioSinkRoot = el;
  }

  getLocalPreviewStream() {
    return this.localStream;
  }

  getRemoteStream(peerId) {
    return this.remoteStreams.get(peerId) || null;
  }

  async start({ selfPeerId, peerIds = [], micOn = true, camOn = true }) {
    this.selfPeerId = String(selfPeerId || '');
    this.micWanted = Boolean(micOn);
    this.camWanted = Boolean(camOn);

    if (!this.started) {
      this.started = true;
    }

    this.syncPeers(peerIds);
    await this.#drainEarlySignals();
  }

  syncPeers(peerIds = []) {
    if (!this.started || !this.selfPeerId) return;
    const targets = new Set(
      (peerIds || [])
        .map((id) => String(id || '').trim())
        .filter((id) => id && id !== this.selfPeerId)
    );

    for (const existingId of [...this.peers.keys()]) {
      if (!targets.has(existingId)) {
        this.#closePeer(existingId);
      }
    }

    for (const remoteId of targets) {
      const slot = this.peers.get(remoteId) || this.#createPeerSlot(remoteId);
      if (this.selfPeerId < remoteId && !slot.offerSent && slot.pc) {
        slot.offerSent = true;
        this.#createAndSendOffer(slot);
      }
    }
  }

  async acquireLocalMedia({ wantMic = this.micWanted, wantCam = this.camWanted, forceCam = false } = {}) {
    this.micWanted = Boolean(wantMic);
    this.camWanted = Boolean(wantCam);

    if (typeof navigator === 'undefined' || !navigator.mediaDevices?.getUserMedia) {
      this.onMediaStatus({
        hasMic: false,
        hasCam: false,
        micOn: false,
        camOn: false,
        error: 'Camera/Mic is browser me available nahi hai (HTTPS link open karein).',
      });
      return { hasMic: false, hasCam: false, error: 'unsupported' };
    }

    const needAudio = Boolean(wantMic && (!this.localAudioTrack || this.localAudioTrack.readyState === 'ended'));
    const needVideo = Boolean(wantCam && (forceCam || !this.localVideoTrack || this.localVideoTrack.readyState === 'ended'));

    if (!needAudio && !needVideo) {
      this.#syncTrackEnabledStates();
      return { hasMic: this.hasMic, hasCam: this.hasCam, error: null };
    }

    if (this.acquiringPromise) {
      return this.acquiringPromise;
    }

    this.acquiringPromise = (async () => {
      let audioTrack = needAudio ? null : this.localAudioTrack;
      let videoTrack = needVideo ? null : this.localVideoTrack;
      let errMsg = '';

      if (needAudio && needVideo) {
        try {
          const stream = await navigator.mediaDevices.getUserMedia({
            audio: AUDIO_CONSTRAINTS,
            video: buildVideoConstraints(this.facingMode),
          });
          audioTrack = stream.getAudioTracks()[0] || null;
          videoTrack = stream.getVideoTracks()[0] || null;
        } catch (err) {
          errMsg = err?.name || err?.message || 'permission_error';
        }
      }

      if (needAudio && !audioTrack) {
        try {
          const aStream = await navigator.mediaDevices.getUserMedia({ audio: AUDIO_CONSTRAINTS, video: false });
          audioTrack = aStream.getAudioTracks()[0] || null;
        } catch (err) {
          errMsg = errMsg || err?.name || 'mic_denied';
        }
      }

      if (needVideo && !videoTrack) {
        try {
          const vStream = await navigator.mediaDevices.getUserMedia({
            audio: false,
            video: buildVideoConstraints(this.facingMode),
          });
          videoTrack = vStream.getVideoTracks()[0] || null;
        } catch {
          try {
            const fallbackStream = await navigator.mediaDevices.getUserMedia({ audio: false, video: true });
            videoTrack = fallbackStream.getVideoTracks()[0] || null;
          } catch (err2) {
            errMsg = errMsg || err2?.name || 'cam_denied';
          }
        }
      }

      if (needAudio && audioTrack) {
        if (this.localAudioTrack && this.localAudioTrack !== audioTrack) {
          try { this.localAudioTrack.stop(); } catch {}
        }
        this.localAudioTrack = audioTrack;
        this.hasMic = true;
      } else {
        this.hasMic = Boolean(this.localAudioTrack && this.localAudioTrack.readyState === 'live');
      }

      if (needVideo && videoTrack) {
        if (this.localVideoTrack && this.localVideoTrack !== videoTrack) {
          try { this.localVideoTrack.stop(); } catch {}
        }
        this.localVideoTrack = videoTrack;
        this.hasCam = true;
      } else {
        this.hasCam = Boolean(this.localVideoTrack && this.localVideoTrack.readyState === 'live');
      }

      this.#rebuildLocalStream();
      this.#syncTrackEnabledStates();
      await this.#attachLocalTracksToAllPeers();

      const status = {
        hasMic: this.hasMic,
        hasCam: this.hasCam,
        micOn: this.hasMic && this.micWanted,
        camOn: this.hasCam && this.camWanted,
        facingMode: this.facingMode,
        error: (!this.hasMic && !this.hasCam && errMsg) ? errMsg : '',
      };
      this.onLocalStream(this.localStream, status);
      this.onMediaStatus(status);
      return status;
    })();

    try {
      return await this.acquiringPromise;
    } finally {
      this.acquiringPromise = null;
    }
  }

  async setMicEnabled(enabled) {
    this.micWanted = Boolean(enabled);
    if (this.micWanted && (!this.localAudioTrack || this.localAudioTrack.readyState !== 'live')) {
      return this.acquireLocalMedia({ wantMic: true, wantCam: this.camWanted });
    }
    this.#syncTrackEnabledStates();
    const status = this.getStatus();
    this.onMediaStatus(status);
    return status;
  }

  async setCamEnabled(enabled) {
    this.camWanted = Boolean(enabled);
    if (this.camWanted && (!this.localVideoTrack || this.localVideoTrack.readyState !== 'live')) {
      return this.acquireLocalMedia({ wantMic: this.micWanted, wantCam: true, forceCam: true });
    }
    this.#syncTrackEnabledStates();
    const status = this.getStatus();
    this.onLocalStream(this.localStream, status);
    this.onMediaStatus(status);
    return status;
  }

  async flipCamera() {
    this.facingMode = this.facingMode === 'user' ? 'environment' : 'user';
    if (!this.camWanted) {
      const status = this.getStatus();
      this.onMediaStatus(status);
      return status;
    }
    // Mobile Chrome requires stopping active camera track before opening the other lens
    if (this.localVideoTrack) {
      try { this.localVideoTrack.stop(); } catch {}
      this.localVideoTrack = null;
      this.hasCam = false;
    }
    return this.acquireLocalMedia({ wantMic: this.micWanted, wantCam: true, forceCam: true });
  }

  getStatus() {
    return {
      hasMic: this.hasMic,
      hasCam: this.hasCam,
      micOn: this.hasMic && this.micWanted,
      camOn: this.hasCam && this.camWanted,
      facingMode: this.facingMode,
      error: '',
    };
  }

  async handleSignal(fromPeerId, kind, payload) {
    const cleanFrom = String(fromPeerId || '').trim();
    if (!cleanFrom || cleanFrom === this.selfPeerId || !payload) return;

    if (!this.started) {
      if (this.earlySignals.length < 80) {
        this.earlySignals.push({ fromPeerId: cleanFrom, kind, payload });
      }
      return;
    }
    await this.#handleSignalInternal(cleanFrom, kind, payload);
  }

  async #drainEarlySignals() {
    if (this.earlySignals.length === 0) return;
    const batch = this.earlySignals.splice(0, this.earlySignals.length);
    for (const item of batch) {
      await this.#handleSignalInternal(item.fromPeerId, item.kind, item.payload);
    }
  }

  async #handleSignalInternal(fromPeerId, kind, payload) {
    const slot = this.peers.get(fromPeerId) || this.#createPeerSlot(fromPeerId);
    const pc = slot.pc;
    if (!pc) return;

    try {
      if (kind === 'offer') {
        const sdpStr = String(payload.sdp || '');
        if (!sdpStr) return;

        const polite = this.selfPeerId > fromPeerId;
        const offerCollision = slot.makingOffer || pc.signalingState !== 'stable';
        if (offerCollision && !polite) {
          return;
        }

        if (offerCollision && polite) {
          try {
            await pc.setLocalDescription({ type: 'rollback' });
          } catch {}
        }

        await pc.setRemoteDescription(new RTCSessionDescription({ type: 'offer', sdp: sdpStr }));
        slot.remoteDescSet = true;
        await this.#drainIceCandidates(slot);

        // Attach local tracks if already captured, reusing negotiated transceivers when present
        await this.#attachTracksToSlot(slot, false);

        const answer = await pc.createAnswer();
        await pc.setLocalDescription(answer);
        this.onSignalOut(fromPeerId, 'answer', { sdp: pc.localDescription.sdp });
        if (slot.queuedOffer && pc.signalingState === 'stable') {
          slot.queuedOffer = false;
          await this.#createAndSendOffer(slot);
        }
      } else if (kind === 'answer') {
        const sdpStr = String(payload.sdp || '');
        if (!sdpStr) return;
        if (pc.signalingState !== 'have-local-offer') return;
        await pc.setRemoteDescription(new RTCSessionDescription({ type: 'answer', sdp: sdpStr }));
        slot.remoteDescSet = true;
        await this.#drainIceCandidates(slot);
        if (slot.queuedOffer && pc.signalingState === 'stable') {
          slot.queuedOffer = false;
          await this.#createAndSendOffer(slot);
        }
      } else if (kind === 'ice') {
        const sdp = String(payload.sdp || '');
        if (!sdp) return;
        const cand = new RTCIceCandidate({
          candidate: sdp,
          sdpMid: payload.sdpMid || null,
          sdpMLineIndex: Number(payload.sdpMLineIndex ?? 0),
        });
        if (slot.remoteDescSet && pc.remoteDescription) {
          await pc.addIceCandidate(cand);
        } else {
          slot.pendingIce.push(cand);
        }
      }
    } catch {
      // Ignore transient signaling race; next sync/renegotiate recovers
    }
  }

  #createPeerSlot(remoteId) {
    if (typeof RTCPeerConnection === 'undefined') {
      const dummy = { remoteId, pc: null, pendingIce: [], remoteDescSet: false, offerSent: false, makingOffer: false };
      this.peers.set(remoteId, dummy);
      return dummy;
    }

    const pc = new RTCPeerConnection({ iceServers: DEFAULT_ICE_SERVERS });
    const remoteStream = new MediaStream();
    this.remoteStreams.set(remoteId, remoteStream);

    const slot = {
      remoteId,
      pc,
      remoteStream,
      remoteDescSet: false,
      offerSent: false,
      makingOffer: false,
      queuedOffer: false,
      pendingIce: [],
      audioSender: null,
      videoSender: null,
    };

    pc.onicecandidate = (ev) => {
      if (!ev.candidate || !ev.candidate.candidate) return;
      this.onSignalOut(remoteId, 'ice', {
        sdpMid: ev.candidate.sdpMid || '',
        sdpMLineIndex: Number(ev.candidate.sdpMLineIndex ?? 0),
        sdp: ev.candidate.candidate,
      });
    };

    pc.ontrack = (ev) => {
      const track = ev.track;
      if (!track) return;
      const stream = this.remoteStreams.get(remoteId) || new MediaStream();
      const alreadyHas = stream.getTracks().some((t) => t.id === track.id);
      if (!alreadyHas) {
        stream.addTrack(track);
      }
      this.remoteStreams.set(remoteId, stream);

      if (track.kind === 'audio') {
        this.#ensureAudioSink(remoteId, stream);
      }
      this.onRemoteStream(remoteId, stream);

      track.onunmute = () => {
        if (track.kind === 'audio') this.#ensureAudioSink(remoteId, stream);
        this.onRemoteStream(remoteId, stream);
      };
    };

    pc.oniceconnectionstatechange = () => {
      if (pc.iceConnectionState === 'failed') {
        try { pc.restartIce?.(); } catch {}
      }
    };

    this.#attachTracksToSlotSync(slot);
    this.peers.set(remoteId, slot);
    return slot;
  }

  #attachTracksToSlotSync(slot) {
    const pc = slot.pc;
    if (!pc || !this.localStream) return;
    if (this.localAudioTrack && this.localAudioTrack.readyState === 'live') {
      slot.audioSender = pc.addTrack(this.localAudioTrack, this.localStream);
    }
    if (this.localVideoTrack && this.localVideoTrack.readyState === 'live') {
      slot.videoSender = pc.addTrack(this.localVideoTrack, this.localStream);
    }
  }

  async #attachLocalTracksToAllPeers() {
    for (const slot of this.peers.values()) {
      await this.#attachTracksToSlot(slot, true);
    }
  }

  async #attachTracksToSlot(slot, allowRenegotiate) {
    const pc = slot.pc;
    if (!pc) return;
    let addedOrUpgraded = false;

    const wantAttach = [
      { kind: 'audio', track: this.localAudioTrack, key: 'audioSender' },
      { kind: 'video', track: this.localVideoTrack, key: 'videoSender' },
    ];

    for (const item of wantAttach) {
      const { kind, track, key } = item;
      if (!track || track.readyState !== 'live') continue;

      if (slot[key]) {
        try {
          if (slot[key].track !== track) {
            await slot[key].replaceTrack(track);
          }
          const matchingTx = pc.getTransceivers?.().find((tx) => tx.sender === slot[key]);
          if (matchingTx && matchingTx.direction !== 'sendrecv') {
            matchingTx.direction = 'sendrecv';
            addedOrUpgraded = true;
          }
        } catch {}
        continue;
      }

      const existingTx = pc.getTransceivers?.().find(
        (tx) => !tx.stopped && (tx.receiver?.track?.kind === kind || tx.sender?.track?.kind === kind)
      );
      if (existingTx) {
        try {
          await existingTx.sender.replaceTrack(track);
          slot[key] = existingTx.sender;
          if (existingTx.direction !== 'sendrecv') {
            existingTx.direction = 'sendrecv';
            addedOrUpgraded = true;
          }
        } catch {}
      } else {
        try {
          slot[key] = pc.addTrack(track, this.localStream || new MediaStream([track]));
          addedOrUpgraded = true;
        } catch {}
      }
    }

    if (allowRenegotiate && addedOrUpgraded && (slot.offerSent || slot.remoteDescSet)) {
      await this.#createAndSendOffer(slot);
    }
  }

  async #createAndSendOffer(slot) {
    const pc = slot.pc;
    if (!pc) return;
    if (slot.makingOffer || pc.signalingState !== 'stable') {
      slot.queuedOffer = true;
      return;
    }
    slot.makingOffer = true;
    slot.queuedOffer = false;
    try {
      const offer = await pc.createOffer({
        offerToReceiveAudio: true,
        offerToReceiveVideo: true,
      });
      if (pc.signalingState !== 'stable') {
        slot.queuedOffer = true;
        return;
      }
      await pc.setLocalDescription(offer);
      slot.offerSent = true;
      this.onSignalOut(slot.remoteId, 'offer', { sdp: pc.localDescription.sdp });
    } catch {
      // Ignored; next state transition recovers
    } finally {
      slot.makingOffer = false;
      if (slot.queuedOffer && pc.signalingState === 'stable') {
        slot.queuedOffer = false;
        this.#createAndSendOffer(slot);
      }
    }
  }

  async #drainIceCandidates(slot) {
    const pc = slot.pc;
    if (!pc || slot.pendingIce.length === 0) return;
    const queue = slot.pendingIce.splice(0, slot.pendingIce.length);
    for (const c of queue) {
      try {
        await pc.addIceCandidate(c);
      } catch {}
    }
  }

  #rebuildLocalStream() {
    const tracks = [];
    if (this.localAudioTrack && this.localAudioTrack.readyState === 'live') {
      tracks.push(this.localAudioTrack);
    }
    if (this.localVideoTrack && this.localVideoTrack.readyState === 'live') {
      tracks.push(this.localVideoTrack);
    }
    this.localStream = new MediaStream(tracks);
  }

  #syncTrackEnabledStates() {
    if (this.localAudioTrack) {
      this.localAudioTrack.enabled = Boolean(this.micWanted);
    }
    if (this.localVideoTrack) {
      this.localVideoTrack.enabled = Boolean(this.camWanted);
    }
  }

  #ensureAudioSink(peerId, remoteStream) {
    if (typeof document === 'undefined') return;
    const audioTracks = remoteStream.getAudioTracks();
    if (audioTracks.length === 0) return;

    let audioEl = this.audioSinks.get(peerId);
    if (!audioEl) {
      audioEl = document.createElement('audio');
      audioEl.autoplay = true;
      audioEl.playsInline = true;
      audioEl.muted = false;
      audioEl.volume = 1.0;
      audioEl.dataset.peerId = peerId;
      this.audioSinks.set(peerId, audioEl);
      if (this.audioSinkRoot) {
        this.audioSinkRoot.appendChild(audioEl);
      }
    }

    const audioOnlyStream = new MediaStream(audioTracks);
    audioEl.srcObject = audioOnlyStream;
    this.#tryPlayAudio(audioEl);
  }

  #tryPlayAudio(audioEl) {
    try {
      const p = audioEl.play?.();
      if (p && typeof p.then === 'function') {
        p.then(() => {
          if (this.audioBlocked) {
            this.audioBlocked = false;
            this.onAudioBlockedChange(false);
          }
        }).catch(() => {
          if (!this.audioBlocked) {
            this.audioBlocked = true;
            this.onAudioBlockedChange(true);
          }
        });
      }
    } catch {}
  }

  unlockAudioPlayback() {
    let anyRetry = false;
    for (const audioEl of this.audioSinks.values()) {
      anyRetry = true;
      this.#tryPlayAudio(audioEl);
    }
    if (!anyRetry && this.audioBlocked) {
      this.audioBlocked = false;
      this.onAudioBlockedChange(false);
    }
  }

  #closePeer(peerId) {
    const slot = this.peers.get(peerId);
    if (slot) {
      try { slot.pc?.close(); } catch {}
      this.peers.delete(peerId);
    }
    this.remoteStreams.delete(peerId);
    const audioEl = this.audioSinks.get(peerId);
    if (audioEl) {
      try { audioEl.pause?.(); audioEl.srcObject = null; audioEl.remove?.(); } catch {}
      this.audioSinks.delete(peerId);
    }
  }

  stop() {
    this.started = false;
    this.earlySignals = [];
    for (const pid of [...this.peers.keys()]) {
      this.#closePeer(pid);
    }
    if (this.localAudioTrack) {
      try { this.localAudioTrack.stop(); } catch {}
      this.localAudioTrack = null;
    }
    if (this.localVideoTrack) {
      try { this.localVideoTrack.stop(); } catch {}
      this.localVideoTrack = null;
    }
    this.localStream = null;
    this.hasMic = false;
    this.hasCam = false;
    this.audioBlocked = false;
    this.onAudioBlockedChange(false);
  }
}

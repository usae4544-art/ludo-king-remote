import assert from 'node:assert/strict';
import test from 'node:test';
import { DEFAULT_ICE_SERVERS, WebRtcMeshManager } from '../public/js/rtc-mesh.js';

function installMockRtcGlobals() {
  const prevRtc = globalThis.RTCPeerConnection;
  const prevSdp = globalThis.RTCSessionDescription;
  const prevIce = globalThis.RTCIceCandidate;
  const prevStream = globalThis.MediaStream;

  class MockMediaStream {
    constructor(tracks = []) {
      this._tracks = [...tracks];
    }
    getTracks() { return this._tracks; }
    getAudioTracks() { return this._tracks.filter((t) => t.kind === 'audio'); }
    getVideoTracks() { return this._tracks.filter((t) => t.kind === 'video'); }
    addTrack(t) { this._tracks.push(t); }
  }

  class MockPeerConnection {
    constructor(cfg) {
      this.config = cfg;
      this.signalingState = 'stable';
      this.localDescription = null;
      this.remoteDescription = null;
      this.closed = false;
      this.onicecandidate = null;
      this.ontrack = null;
      this.oniceconnectionstatechange = null;
    }
    addTrack() { return { track: null, replaceTrack: async () => {} }; }
    getTransceivers() { return []; }
    async createOffer() { return { type: 'offer', sdp: 'v=0-mock-offer' }; }
    async createAnswer() { return { type: 'answer', sdp: 'v=0-mock-answer' }; }
    async setLocalDescription(desc) {
      this.localDescription = desc;
      this.signalingState = desc.type === 'offer' ? 'have-local-offer' : 'stable';
      this.onicecandidate?.({
        candidate: { candidate: 'candidate:1 1 UDP 123 127.0.0.1 9999 typ host', sdpMid: '0', sdpMLineIndex: 0 },
      });
    }
    async setRemoteDescription(desc) {
      this.remoteDescription = desc;
      this.signalingState = desc.type === 'offer' ? 'have-remote-offer' : 'stable';
    }
    async addIceCandidate() {}
    close() { this.closed = true; }
  }

  globalThis.MediaStream = MockMediaStream;
  globalThis.RTCSessionDescription = class { constructor(init) { Object.assign(this, init); } };
  globalThis.RTCIceCandidate = class { constructor(init) { Object.assign(this, init); } };
  globalThis.RTCPeerConnection = MockPeerConnection;

  return () => {
    globalThis.RTCPeerConnection = prevRtc;
    globalThis.RTCSessionDescription = prevSdp;
    globalThis.RTCIceCandidate = prevIce;
    globalThis.MediaStream = prevStream;
  };
}

test('includes STUN servers for Android and Web NAT traversal', () => {
  assert.ok(DEFAULT_ICE_SERVERS.length >= 4);
  assert.ok(DEFAULT_ICE_SERVERS.some((s) => s.urls.includes('stun.l.google.com')));
});

test('buffers early signals until start() and completes Android<->Web offer/answer/ice handshake', async () => {
  const restore = installMockRtcGlobals();
  try {
    const sentFromA = [];
    const sentFromB = [];

    const meshA = new WebRtcMeshManager({
      onSignalOut: (toPeerId, kind, payload) => sentFromA.push({ toPeerId, kind, payload }),
    });
    const meshB = new WebRtcMeshManager({
      onSignalOut: (toPeerId, kind, payload) => sentFromB.push({ toPeerId, kind, payload }),
    });

    const androidId = '1a2b3c4d5e6f';
    const webId = 'w_test_9911';

    // Smaller peer ID (Android) starts first and sends offer + ice before Web B starts
    await meshA.start({ selfPeerId: androidId, peerIds: [androidId, webId], micOn: true, camOn: true });
    await new Promise((r) => setTimeout(r, 20));

    assert.ok(sentFromA.some((s) => s.toPeerId === webId && s.kind === 'offer'));
    assert.ok(sentFromA.some((s) => s.toPeerId === webId && s.kind === 'ice'));

    // Web B receives offer + ice BEFORE start() is invoked
    for (const pkt of sentFromA) {
      await meshB.handleSignal(androidId, pkt.kind, pkt.payload);
    }
    assert.equal(meshB.earlySignals.length, sentFromA.length);

    // Once Web B starts, early signals drain automatically and produce answer + ice back to A
    await meshB.start({ selfPeerId: webId, peerIds: [androidId, webId], micOn: true, camOn: true });
    await new Promise((r) => setTimeout(r, 20));

    assert.equal(meshB.earlySignals.length, 0);
    assert.ok(sentFromB.some((s) => s.toPeerId === androidId && s.kind === 'answer'));

    // Deliver B's answer & ice back to A
    for (const pkt of sentFromB) {
      await meshA.handleSignal(webId, pkt.kind, pkt.payload);
    }
    assert.equal(meshA.peers.get(webId).remoteDescSet, true);
    assert.equal(meshB.peers.get(androidId).remoteDescSet, true);

    meshA.stop();
    meshB.stop();
    assert.equal(meshA.started, false);
    assert.equal(meshA.peers.size, 0);
  } finally {
    restore();
  }
});

test('falls back cleanly when getUserMedia is unavailable', async () => {
  const prevNav = Object.getOwnPropertyDescriptor(globalThis, 'navigator');
  let reported = null;
  const mesh = new WebRtcMeshManager({
    onMediaStatus: (st) => { reported = st; },
  });
  const res = await mesh.acquireLocalMedia({ wantMic: true, wantCam: true });
  assert.equal(res.hasMic, false);
  assert.equal(res.hasCam, false);
  assert.ok(reported);
  assert.equal(reported.micOn, false);
  if (prevNav) Object.defineProperty(globalThis, 'navigator', prevNav);
});

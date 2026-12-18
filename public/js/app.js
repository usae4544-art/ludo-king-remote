import {
  COLORS,
  COLOR_META,
  PAWN_MODELS,
  PAWN_MODEL_META,
  getDefaultActiveColors,
  getTokenCoords,
} from './board.js';
import {
  applyRemoteDiceOverride,
  chooseBestAiMove,
  commitTokenMove,
  createMatch,
  getCurrentColor,
  getLegalMoves,
  hasSingleDistinctMove,
  resolveDiceRoll,
} from './engine.js';
import {
  createRelayClient,
  formatPairingCode,
  generatePairingCode,
  normalizePairingCode,
} from './relay.js';
import { WebRtcMeshManager } from './rtc-mesh.js';
import { sound, triggerHaptic } from './sound.js';
import { LudoBoardUI, buildPawnPreviewHtml } from './ui-board.js';
import { RemoteControllerUI } from './ui-remote.js';

const STORAGE_HOST_CODE = 'ludo_king_host_code_v1';
const STORAGE_LAST_REMOTE_CODE = 'ludo_king_last_remote_code_v1';
const STORAGE_AVATAR_PHOTO = 'ludo_king_avatar_photo_v1';
const STORAGE_PLAYER_NAME = 'ludo_king_player_name_v1';
const STORAGE_PAWN_MODEL = 'ludo_king_pawn_model_v1';

class LudoApp {
  constructor() {
    this.view = 'lobby'; // 'lobby' | 'board' | 'remote' | 'online'
    this.soundMuted = false;

    this.avatarDataUrl = this.loadAvatarPhoto();
    const savedName = this.loadSavedName();
    const savedPawnModel = this.loadSavedPawnModel();

    this.lobbyConfig = {
      mode: 'ai', // 'pass' | 'ai' | 'quick'
      playerCount: 2,
      difficulty: 'smart',
      humanColor: 'blue',
      pawnModel: savedPawnModel,
      threeSixesRule: true,
      quickWithBots: true,
      quickRules: false,
      theme: 'royal',
      seatRoles: {
        blue: 'human',
        red: 'off',
        green: 'ai',
        yellow: 'off',
      },
      names: {
        blue: savedName || 'You',
        red: 'Robo Red',
        green: 'Robo Green',
        yellow: 'Robo Yellow',
      },
    };

    this.matchState = null;
    this.legalMoves = [];
    this.isAnimatingMove = false;
    this.aiTimer = null;
    this.rollTimer = null;

    this.hostCode = this.loadOrCreateHostCode();
    this.hostRelay = null;
    this.hostRelayStatus = { online: false, transports: [] };
    this.remotePeerSeenAt = 0;
    this.hostCodeRevealedOnLobby = false;

    this.remoteRelay = null;
    this.remoteHelloTimer = null;
    this.remoteConnectTimeout = null;
    this.remoteConnected = false;

    // Online Room state
    this.onlineRelay = null;
    this.onlineJoinTimer = null;
    this.onlineConnectTimeout = null;
    this.seenChatIds = new Set();
    this.peerVideoEls = new Map();
    this.onlineState = {
      tab: 'create', // 'create' | 'join'
      isHost: true,
      inRoom: false,
      connecting: false,
      roomCode: '',
      joinCode: '',
      playerName: savedName || 'Player',
      targetCount: 2,
      quickMode: false,
      myColor: 'blue',
      members: [],
      statusMsg: '',
      errorMsg: '',
      chatMessages: [],
      unreadChat: 0,
      chatOpen: false,
      micEnabled: true,
      camEnabled: true,
      frontCamera: true,
      hasMic: false,
      hasCam: false,
      peerMedia: {},
      audioBlocked: false,
      zoomColor: null,
    };

    this.rtcMesh = new WebRtcMeshManager({
      onSignalOut: (toPeerId, signalKind, payload) => {
        if (!this.onlineRelay) return;
        this.onlineRelay.send({
          type: 'RTC_SIGNAL',
          fromPeerId: this.onlineRelay.selfId,
          toPeerId,
          signalKind,
          payload,
        });
      },
      onLocalStream: (stream, status) => {
        const selfId = this.onlineRelay?.selfId;
        if (selfId) {
          this.syncPeerVideoEl(selfId, stream, true);
        }
        this.applyLocalMediaStatus(status);
      },
      onRemoteStream: (peerId, stream) => {
        this.syncPeerVideoEl(peerId, stream, false);
        if (this.view === 'online') this.renderOnlineLobby();
        if (this.view === 'board' && this.matchState?.mode === 'online') this.refreshBoardUi();
        if (!this.modalVideoZoom.classList.contains('hidden')) this.renderVideoZoomModal();
      },
      onMediaStatus: (status) => {
        this.applyLocalMediaStatus(status);
      },
      onAudioBlockedChange: (blocked) => {
        this.onlineState.audioBlocked = Boolean(blocked);
        if (this.view === 'online') this.renderOnlineLobby();
        if (this.view === 'board' && this.matchState?.mode === 'online') this.refreshBoardUi();
      },
    });

    this.cacheDom();
    this.initSubViews();
    this.bindEvents();
    this.startHostRelay();
    this.renderLobby();
    this.applyTheme(this.lobbyConfig.theme);
    this.checkUrlRoomInvite();
  }

  loadSavedName() {
    try {
      return localStorage.getItem(STORAGE_PLAYER_NAME) || '';
    } catch {
      return '';
    }
  }

  loadSavedPawnModel() {
    try {
      const m = localStorage.getItem(STORAGE_PAWN_MODEL);
      return PAWN_MODELS.includes(m) ? m : 'classic';
    } catch {
      return 'classic';
    }
  }

  loadAvatarPhoto() {
    try {
      return localStorage.getItem(STORAGE_AVATAR_PHOTO) || null;
    } catch {
      return null;
    }
  }

  loadOrCreateHostCode() {
    try {
      const saved = normalizePairingCode(localStorage.getItem(STORAGE_HOST_CODE));
      if (saved.length === 6) return saved;
      const fresh = generatePairingCode();
      localStorage.setItem(STORAGE_HOST_CODE, fresh);
      return fresh;
    } catch {
      return generatePairingCode();
    }
  }

  saveHostCode(code) {
    this.hostCode = code;
    try {
      localStorage.setItem(STORAGE_HOST_CODE, code);
    } catch {}
  }

  cacheDom() {
    this.screenLobby = document.getElementById('screenLobby');
    this.screenBoard = document.getElementById('screenBoard');
    this.screenRemote = document.getElementById('screenRemote');
    this.screenOnline = document.getElementById('screenOnline');

    this.modalSettings = document.getElementById('modalSettings');
    this.modalPairing = document.getElementById('modalPairing');
    this.modalWinner = document.getElementById('modalWinner');
    this.modalChat = document.getElementById('modalChat');
    this.modalVideoZoom = document.getElementById('modalVideoZoom');
    this.videoZoomStage = document.getElementById('videoZoomStage');
    this.videoZoomTitle = document.getElementById('videoZoomTitle');
    this.videoZoomStatus = document.getElementById('videoZoomStatus');
    this.rtcAudioSinks = document.getElementById('rtcAudioSinks');
    this.rtcMesh.setAudioSinkRoot(this.rtcAudioSinks);

    this.lobbySoundBtn = document.getElementById('btnLobbySound');
    this.lobbyCodeValue = document.getElementById('lobbyCodeValue');
    this.btnLobbyToggleCode = document.getElementById('btnLobbyToggleCode');
    this.btnLobbyCopyCode = document.getElementById('btnLobbyCopyCode');
    this.lobbyRelayDot = document.getElementById('lobbyRelayDot');
    this.lobbyRelayText = document.getElementById('lobbyRelayText');
    this.lobbyAvatarPreview = document.getElementById('lobbyAvatarPreview');
    this.photoUploadInput = document.getElementById('inputAvatarPhoto');
    this.btnRemovePhoto = document.getElementById('btnRemovePhoto');

    this.lobbySummaryBadge = document.getElementById('lobbySummaryBadge');
    this.presetSectionLabel = document.getElementById('presetSectionLabel');
    this.playerSeatsGrid = document.getElementById('playerSeatsGrid');
    this.aiDifficultyRow = document.getElementById('aiDifficultyRow');
    this.pawnModelsGrid = document.getElementById('pawnModelsGrid');
    this.chkQuickRule = document.getElementById('chkQuickRule');

    this.pairingCodeDisplay = document.getElementById('pairingCodeDisplay');
    this.pairingStatusText = document.getElementById('pairingStatusText');
    this.pairingRelayBadge = document.getElementById('pairingRelayBadge');
    this.toastEl = document.getElementById('appToast');

    // Online Room elements
    this.onlineSetupCard = document.getElementById('onlineSetupCard');
    this.onlineRoomCard = document.getElementById('onlineRoomCard');
    this.onlineNameInput = document.getElementById('onlinePlayerName');
    this.onlineCreateOpts = document.getElementById('onlineCreateOpts');
    this.onlineJoinOpts = document.getElementById('onlineJoinOpts');
    this.onlineJoinCodeInput = document.getElementById('onlineJoinCode');
    this.onlineErrorEl = document.getElementById('onlineErrorMsg');
    this.onlineCodeShow = document.getElementById('onlineRoomCodeDisplay');
    this.onlineInviteUrlEl = document.getElementById('onlineInviteUrlText');
    this.onlineMembersList = document.getElementById('onlineMembersList');
    this.onlineStatusMsgEl = document.getElementById('onlineLobbyStatus');
    this.btnOnlineStartMatch = document.getElementById('btnOnlineStartMatch');
    this.btnOnlineLobbyMic = document.getElementById('btnOnlineLobbyMic');
    this.btnOnlineLobbyCam = document.getElementById('btnOnlineLobbyCam');
    this.btnOnlineLobbyFlip = document.getElementById('btnOnlineLobbyFlip');
    this.btnOnlineLobbyAudioUnlock = document.getElementById('btnOnlineLobbyAudioUnlock');

    // Chat Modal
    this.chatLogEl = document.getElementById('chatMessagesList');
    this.chatInputEl = document.getElementById('chatInputBox');
  }

  initSubViews() {
    this.boardUi = new LudoBoardUI(this.screenBoard, {
      onRollClick: (color) => this.handleDiceClick(color),
      onTokenClick: (color, idx) => this.handleTokenClick(color, idx),
      onToggleSound: () => this.toggleSound(),
      onOpenSettings: () => this.openSettingsModal(),
      onOpenPairing: () => this.openPairingModal(),
      onQuickChat: (txt) => this.sendOnlineChat(txt),
      onOpenChat: () => this.openChatModal(),
      onToggleMic: () => this.toggleOnlineMic(),
      onToggleCam: () => this.toggleOnlineCam(),
      onFlipCam: () => this.flipOnlineCam(),
      onUnlockAudio: () => this.unlockOnlineAudio(),
      onInspectPeerVideo: (color) => this.openVideoZoomForColor(color),
    });

    this.remoteUi = new RemoteControllerUI(this.screenRemote, {
      onBack: () => {
        this.disconnectRemote();
        this.switchView('lobby');
      },
      onConnect: (code) => this.connectRemote(code),
      onDisconnect: () => this.disconnectRemote(),
      onSendDice: (cmd) => this.sendRemoteDiceCmd(cmd),
    });

    try {
      const lastCode = localStorage.getItem(STORAGE_LAST_REMOTE_CODE) || '';
      this.remoteUi.setRecentCode(lastCode);
    } catch {}
  }

  bindEvents() {
    this.lobbySoundBtn.addEventListener('click', () => this.toggleSound());

    // 3D Photo Avatar upload
    document.getElementById('btnUploadPhoto').addEventListener('click', () => {
      this.photoUploadInput.click();
    });
    this.photoUploadInput.addEventListener('change', (e) => {
      const file = e.target.files?.[0];
      if (!file) return;
      this.processUploadedPhoto(file);
    });
    this.btnRemovePhoto.addEventListener('click', () => {
      this.avatarDataUrl = null;
      try { localStorage.removeItem(STORAGE_AVATAR_PHOTO); } catch {}
      this.renderLobby();
      this.showToast('Photo removed');
    });

    document.querySelectorAll('[data-theme]').forEach((btn) => {
      btn.addEventListener('click', () => {
        this.lobbyConfig.theme = btn.dataset.theme;
        this.applyTheme(this.lobbyConfig.theme);
        this.renderLobby();
      });
    });

    document.querySelectorAll('[data-mode]').forEach((btn) => {
      btn.addEventListener('click', () => {
        const mode = btn.dataset.mode;
        this.applyModePreset(mode, 2);
        this.renderLobby();
      });
    });

    document.querySelectorAll('[data-pcount]').forEach((btn) => {
      btn.addEventListener('click', () => {
        const cnt = Number(btn.dataset.pcount);
        this.applyModePreset(this.lobbyConfig.mode, cnt);
        this.renderLobby();
      });
    });

    document.querySelectorAll('[data-diff]').forEach((btn) => {
      btn.addEventListener('click', () => {
        this.lobbyConfig.difficulty = btn.dataset.diff === 'easy' ? 'easy' : 'smart';
        this.renderLobby();
      });
    });

    this.chkQuickRule.checked = this.lobbyConfig.quickRules;
    this.chkQuickRule.addEventListener('change', () => {
      if (this.lobbyConfig.mode === 'quick') {
        this.chkQuickRule.checked = true;
        return;
      }
      this.lobbyConfig.quickRules = this.chkQuickRule.checked;
    });

    const threeSixToggle = document.getElementById('chkThreeSixes');
    threeSixToggle.checked = this.lobbyConfig.threeSixesRule;
    threeSixToggle.addEventListener('change', () => {
      this.lobbyConfig.threeSixesRule = threeSixToggle.checked;
    });

    document.getElementById('btnStartMatch').addEventListener('click', () => {
      this.startMatch();
    });

    document.getElementById('btnOpenOnlineMode').addEventListener('click', () => {
      this.onlineState.tab = 'create';
      this.switchView('online');
      this.renderOnlineLobby();
    });

    document.getElementById('btnOpenRemoteMode').addEventListener('click', () => {
      this.switchView('remote');
    });

    this.btnLobbyToggleCode.addEventListener('click', () => {
      this.hostCodeRevealedOnLobby = !this.hostCodeRevealedOnLobby;
      this.renderLobbyPairingChip();
    });

    this.btnLobbyCopyCode.addEventListener('click', () => {
      this.copyText(this.hostCode, `Code copied: ${this.hostCode}`);
    });

    // Online Room events
    document.getElementById('btnOnlineBack').addEventListener('click', () => {
      this.leaveOnlineRoom();
      this.switchView('lobby');
    });
    document.getElementById('tabOnlineCreate').addEventListener('click', () => {
      this.onlineState.tab = 'create';
      this.renderOnlineLobby();
    });
    document.getElementById('tabOnlineJoin').addEventListener('click', () => {
      this.onlineState.tab = 'join';
      this.renderOnlineLobby();
    });
    this.onlineNameInput.addEventListener('input', () => {
      this.onlineState.playerName = this.onlineNameInput.value;
      try { localStorage.setItem(STORAGE_PLAYER_NAME, this.onlineState.playerName); } catch {}
    });
    document.querySelectorAll('[data-ocount]').forEach((btn) => {
      btn.addEventListener('click', () => {
        this.onlineState.targetCount = Number(btn.dataset.ocount);
        this.renderOnlineLobby();
      });
    });
    document.getElementById('chkOnlineQuick').addEventListener('change', (e) => {
      this.onlineState.quickMode = e.target.checked;
    });
    document.getElementById('btnCreateOnlineRoom').addEventListener('click', () => {
      this.createOnlineRoom();
    });
    document.getElementById('btnJoinOnlineRoom').addEventListener('click', () => {
      this.joinOnlineRoom();
    });
    this.onlineJoinCodeInput.addEventListener('input', () => {
      const clean = normalizePairingCode(this.onlineJoinCodeInput.value);
      this.onlineJoinCodeInput.value = clean;
      this.onlineState.joinCode = clean;
      this.onlineState.errorMsg = '';
      this.onlineErrorEl.textContent = '';
    });
    document.getElementById('btnCopyOnlineCode').addEventListener('click', () => {
      this.copyText(this.onlineState.roomCode, `Room Code copied: ${this.onlineState.roomCode}`);
    });
    document.getElementById('btnCopyOnlineLink').addEventListener('click', () => {
      this.copyText(this.getInviteUrl(), 'Play Link copied!');
    });
    document.getElementById('btnShareOnlineLink').addEventListener('click', () => {
      this.shareOnlineInviteLink();
    });
    document.getElementById('btnOnlineLobbyChat').addEventListener('click', () => {
      this.openChatModal();
    });
    this.btnOnlineLobbyMic.addEventListener('click', () => this.toggleOnlineMic());
    this.btnOnlineLobbyCam.addEventListener('click', () => this.toggleOnlineCam());
    this.btnOnlineLobbyFlip.addEventListener('click', () => this.flipOnlineCam());
    this.btnOnlineLobbyAudioUnlock.addEventListener('click', () => this.unlockOnlineAudio());
    this.btnOnlineStartMatch.addEventListener('click', () => {
      this.startOnlineMatch();
    });

    // Video zoom spotlight modal
    document.getElementById('btnCloseVideoZoom').addEventListener('click', () => {
      this.closeVideoZoomModal();
    });
    this.modalVideoZoom.addEventListener('click', (e) => {
      if (e.target === this.modalVideoZoom) this.closeVideoZoomModal();
    });

    // Auto-unlock WebRTC audio on any tap inside active online session
    document.addEventListener('pointerdown', () => {
      if (this.onlineState.inRoom && this.onlineState.audioBlocked) {
        this.rtcMesh.unlockAudioPlayback();
      }
    }, { passive: true });

    // Chat modal
    document.getElementById('btnCloseChat').addEventListener('click', () => {
      this.closeChatModal();
    });
    document.getElementById('btnSendChat').addEventListener('click', () => {
      this.sendOnlineChat(this.chatInputEl.value);
      this.chatInputEl.value = '';
    });
    this.chatInputEl.addEventListener('keydown', (e) => {
      if (e.key === 'Enter') {
        this.sendOnlineChat(this.chatInputEl.value);
        this.chatInputEl.value = '';
      }
    });
    document.querySelectorAll('[data-qphrase]').forEach((btn) => {
      btn.addEventListener('click', () => {
        this.sendOnlineChat(btn.dataset.qphrase);
      });
    });

    // Settings modal buttons
    document.getElementById('btnCloseSettings').addEventListener('click', () => {
      this.modalSettings.classList.add('hidden');
    });
    document.getElementById('btnSettingsSound').addEventListener('click', () => {
      this.toggleSound();
      this.updateSettingsModalText();
    });
    document.getElementById('btnSettingsRestart').addEventListener('click', () => {
      this.modalSettings.classList.add('hidden');
      if (this.matchState?.mode === 'online') {
        if (this.onlineState.isHost) this.startOnlineMatch();
        else this.showToast('Only Room Host can restart');
      } else {
        this.startMatch();
      }
    });
    document.getElementById('btnSettingsLobby').addEventListener('click', () => {
      this.modalSettings.classList.add('hidden');
      this.exitMatchToLobby();
    });

    let verTaps = 0;
    let verTimer = null;
    document.getElementById('settingsVersionTap').addEventListener('click', () => {
      verTaps += 1;
      clearTimeout(verTimer);
      if (verTaps >= 3) {
        verTaps = 0;
        this.modalSettings.classList.add('hidden');
        this.openPairingModal();
        return;
      }
      verTimer = setTimeout(() => { verTaps = 0; }, 1200);
    });

    // Secret pairing modal buttons
    document.getElementById('btnClosePairing').addEventListener('click', () => {
      this.modalPairing.classList.add('hidden');
    });
    this.modalPairing.addEventListener('click', (e) => {
      if (e.target === this.modalPairing) this.modalPairing.classList.add('hidden');
    });
    document.getElementById('btnCopyPairingCode').addEventListener('click', () => {
      this.copyText(this.hostCode, `Copied: ${this.hostCode}`);
    });
    document.getElementById('btnRotatePairingCode').addEventListener('click', () => {
      const next = generatePairingCode();
      this.saveHostCode(next);
      this.remotePeerSeenAt = 0;
      this.startHostRelay();
      this.renderPairingModal();
      this.renderLobbyPairingChip();
      this.showToast('New pairing code ready');
    });

    // Winner modal buttons
    document.getElementById('btnWinnerAgain').addEventListener('click', () => {
      this.modalWinner.classList.add('hidden');
      if (this.matchState?.mode === 'online') {
        if (this.onlineState.isHost) this.startOnlineMatch();
        else this.showToast('Waiting for Room Host');
      } else {
        this.startMatch();
      }
    });
    document.getElementById('btnWinnerLobby').addEventListener('click', () => {
      this.modalWinner.classList.add('hidden');
      this.exitMatchToLobby();
    });

    setInterval(() => {
      if (this.hostRelay && this.remotePeerSeenAt && Date.now() - this.remotePeerSeenAt < 90000) {
        this.broadcastHostState();
      }
    }, 4500);
  }

  checkUrlRoomInvite() {
    try {
      const params = new URLSearchParams(window.location.search);
      const room = normalizePairingCode(params.get('room') || '');
      if (room.length === 6) {
        this.onlineState.tab = 'join';
        this.onlineState.joinCode = room;
        this.onlineJoinCodeInput.value = room;
        this.switchView('online');
        this.renderOnlineLobby();
        this.showToast(`Room ${room} link opened! Apna naam daal kar Join karein.`);
        return;
      }
    } catch {}
    this.switchView('lobby');
  }

  processUploadedPhoto(file) {
    const reader = new FileReader();
    reader.onload = () => {
      const img = new Image();
      img.onload = () => {
        const size = 160;
        const canvas = document.createElement('canvas');
        canvas.width = size;
        canvas.height = size;
        const ctx = canvas.getContext('2d');
        const side = Math.min(img.width, img.height);
        const sx = (img.width - side) / 2;
        const sy = (img.height - side) / 2;
        ctx.filter = 'contrast(1.12) saturate(1.25)';
        ctx.drawImage(img, sx, sy, side, side, 0, 0, size, size);
        const dataUrl = canvas.toDataURL('image/jpeg', 0.86);
        this.avatarDataUrl = dataUrl;
        try { localStorage.setItem(STORAGE_AVATAR_PHOTO, dataUrl); } catch {}
        this.renderLobby();
        this.showToast('3D Avatar Photo saved!');
      };
      img.src = reader.result;
    };
    reader.readAsDataURL(file);
  }

  applyTheme(theme) {
    document.body.dataset.theme = theme || 'royal';
  }

  switchView(name) {
    this.view = name;
    this.screenLobby.classList.toggle('hidden', name !== 'lobby');
    this.screenBoard.classList.toggle('hidden', name !== 'board');
    this.screenRemote.classList.toggle('hidden', name !== 'remote');
    this.screenOnline.classList.toggle('hidden', name !== 'online');
  }

  toggleSound() {
    this.soundMuted = !this.soundMuted;
    sound.setMuted(this.soundMuted);
    this.lobbySoundBtn.textContent = this.soundMuted ? '🔇' : '🔊';
    if (this.matchState) {
      this.refreshBoardUi();
    }
  }

  showToast(msg) {
    this.toastEl.textContent = msg;
    this.toastEl.classList.add('show');
    clearTimeout(this.toastTimer);
    this.toastTimer = setTimeout(() => {
      this.toastEl.classList.remove('show');
    }, 2400);
  }

  copyText(text, toastMsg = 'Copied!') {
    try {
      if (window.AndroidBridge?.copyText) {
        window.AndroidBridge.copyText(text);
        this.showToast(toastMsg);
        return;
      }
      if (navigator.clipboard?.writeText) {
        navigator.clipboard.writeText(text).then(() => this.showToast(toastMsg))
          .catch(() => this.showToast(text));
        return;
      }
    } catch {}
    this.showToast(text);
  }

  applyModePreset(mode, count) {
    this.lobbyConfig.mode = mode;
    if (mode === 'quick') this.lobbyConfig.quickRules = true;
    else if (mode === 'pass') this.lobbyConfig.quickRules = false;
    this.chkQuickRule.checked = Boolean(this.lobbyConfig.quickRules || mode === 'quick');

    const activeColors = getDefaultActiveColors(count);
    const useBots = mode === 'ai' || (mode === 'quick' && this.lobbyConfig.quickWithBots);
    const primaryHuman = activeColors.includes(this.lobbyConfig.humanColor)
      ? this.lobbyConfig.humanColor
      : activeColors[0];
    const savedName = (this.loadSavedName() || '').trim() || 'You';
    let humanNum = 1;

    for (const c of getDefaultActiveColors(4)) {
      const role = !activeColors.includes(c)
        ? 'off'
        : (useBots && c !== primaryHuman ? 'ai' : 'human');
      this.lobbyConfig.seatRoles[c] = role;

      const cur = (this.lobbyConfig.names[c] || '').trim();
      const isDefault = !cur || cur === 'You' || cur === savedName
        || cur.startsWith('Player ') || cur.startsWith('Robo ') || cur.startsWith('Bot ');
      if (isDefault && role !== 'off') {
        const nice = `${c[0].toUpperCase()}${c.slice(1)}`;
        this.lobbyConfig.names[c] = role === 'human'
          ? (useBots || humanNum === 1 ? savedName : `Player ${humanNum}`)
          : `Robo ${nice}`;
      }
      if (role === 'human') humanNum += 1;
    }

    this.lobbyConfig.playerCount = activeColors.length;
    this.lobbyConfig.humanColor = primaryHuman;
  }

  cycleSeatRole(color) {
    const order = ['human', 'ai', 'off'];
    const curRole = this.lobbyConfig.seatRoles[color] || 'off';
    const startIdx = Math.max(0, order.indexOf(curRole));
    let nextRole = curRole;

    for (let step = 1; step <= order.length; step += 1) {
      const cand = order[(startIdx + step) % order.length];
      const tempRoles = { ...this.lobbyConfig.seatRoles, [color]: cand };
      const activeCount = COLORS.filter((c) => (tempRoles[c] || 'off') !== 'off').length;
      const humanCount = COLORS.filter((c) => tempRoles[c] === 'human').length;
      if (activeCount >= 2 && humanCount >= 1) {
        nextRole = cand;
        break;
      }
    }

    this.lobbyConfig.seatRoles[color] = nextRole;
    const savedName = (this.loadSavedName() || '').trim() || 'You';
    const cur = (this.lobbyConfig.names[color] || '').trim();
    const isDefault = !cur || cur === 'You' || cur === savedName
      || cur.startsWith('Player ') || cur.startsWith('Robo ') || cur.startsWith('Bot ');
    if (isDefault) {
      const nice = `${color[0].toUpperCase()}${color.slice(1)}`;
      const humansNow = COLORS.filter((c) => this.lobbyConfig.seatRoles[c] === 'human').length;
      if (nextRole === 'human') {
        this.lobbyConfig.names[color] = humansNow === 1 ? savedName : `Player ${COLORS.indexOf(color) + 1}`;
      } else if (nextRole === 'ai') {
        this.lobbyConfig.names[color] = `Robo ${nice}`;
      }
    }

    const active = getDefaultActiveColors(4).filter((c) => (this.lobbyConfig.seatRoles[c] || 'off') !== 'off');
    this.lobbyConfig.playerCount = Math.max(2, active.length);
    this.lobbyConfig.humanColor = active.find((c) => this.lobbyConfig.seatRoles[c] === 'human') || active[0];
    if (this.lobbyConfig.mode === 'quick') {
      this.lobbyConfig.quickWithBots = active.some((c) => this.lobbyConfig.seatRoles[c] === 'ai');
    }
    this.renderLobby();
  }

  renderLobby() {
    this.lobbySoundBtn.textContent = this.soundMuted ? '🔇' : '🔊';

    if (this.avatarDataUrl) {
      this.lobbyAvatarPreview.innerHTML = `<img src="${this.avatarDataUrl}" class="lobby-avatar-img" alt="3d" />`;
      this.btnRemovePhoto.classList.remove('hidden');
    } else {
      this.lobbyAvatarPreview.textContent = '👑';
      this.btnRemovePhoto.classList.add('hidden');
    }

    document.querySelectorAll('[data-theme]').forEach((btn) => {
      btn.classList.toggle('active', btn.dataset.theme === this.lobbyConfig.theme);
    });
    document.querySelectorAll('[data-mode]').forEach((btn) => {
      btn.classList.toggle('active', btn.dataset.mode === this.lobbyConfig.mode);
    });

    const activeSeats = getDefaultActiveColors(4).filter((c) => (this.lobbyConfig.seatRoles[c] || 'off') !== 'off');
    const humanCount = activeSeats.filter((c) => this.lobbyConfig.seatRoles[c] === 'human').length;
    const aiCount = activeSeats.filter((c) => this.lobbyConfig.seatRoles[c] === 'ai').length;
    const isBotPresetMode = this.lobbyConfig.mode === 'ai' || (this.lobbyConfig.mode === 'quick' && aiCount > 0);

    if (this.lobbySummaryBadge) {
      this.lobbySummaryBadge.textContent = aiCount > 0
        ? `${humanCount} User vs ${aiCount} Bot${aiCount > 1 ? 's' : ''}`
        : `${humanCount} Friends Offline`;
    }
    if (this.presetSectionLabel) {
      this.presetSectionLabel.textContent = this.lobbyConfig.mode === 'ai'
        ? 'QUICK MATCH PRESET'
        : 'PLAYER COUNT PRESET';
    }

    document.querySelectorAll('[data-pcount]').forEach((btn) => {
      const cnt = Number(btn.dataset.pcount);
      btn.classList.toggle('active', cnt === activeSeats.length);
      btn.textContent = isBotPresetMode ? `1v${cnt - 1} Bot${cnt - 1 > 1 ? 's' : ''}` : `${cnt}P`;
    });

    this.aiDifficultyRow.classList.toggle('hidden', aiCount === 0);
    document.querySelectorAll('[data-diff]').forEach((btn) => {
      btn.classList.toggle('active', btn.dataset.diff === this.lobbyConfig.difficulty);
    });

    // 2x2 Interactive Seat Cards (Red, Green, Blue, Yellow)
    const seatOrder = ['red', 'green', 'blue', 'yellow'];
    this.playerSeatsGrid.innerHTML = seatOrder.map((c) => {
      const role = this.lobbyConfig.seatRoles[c] || 'off';
      const isOff = role === 'off';
      const isAi = role === 'ai';
      const pillLabel = role === 'human' ? '👤 User' : role === 'ai' ? '🤖 Bot' : '✕ Off';
      const val = this.lobbyConfig.names[c] || '';
      return `
        <div class="seat-card seat-${c} ${isOff ? 'is-off' : ''}">
          <div class="seat-card-top">
            <span class="seat-color-tag">
              <span class="name-dot" style="background:${COLOR_META[c].hex}"></span>
              ${COLOR_META[c].label}
            </span>
            <button type="button" class="seat-role-pill role-${role}" data-seat-role="${c}">${pillLabel}</button>
          </div>
          ${isOff
            ? `<button type="button" class="seat-add-btn" data-seat-add="${c}">+ Add Player/Bot</button>`
            : `<input type="text" class="seat-name-inp" maxlength="14" data-name-color="${c}" value="${this.escapeAttr(val)}" placeholder="${isAi ? 'Bot Name' : 'Player Name'}" />`
          }
        </div>
      `;
    }).join('');

    this.playerSeatsGrid.querySelectorAll('[data-seat-role], [data-seat-add]').forEach((btn) => {
      btn.addEventListener('click', () => {
        const col = btn.dataset.seatRole || btn.dataset.seatAdd;
        if (col) this.cycleSeatRole(col);
      });
    });

    this.playerSeatsGrid.querySelectorAll('[data-name-color]').forEach((inp) => {
      inp.addEventListener('input', () => {
        const c = inp.dataset.nameColor;
        this.lobbyConfig.names[c] = inp.value;
        if (c === this.lobbyConfig.humanColor) {
          try { localStorage.setItem(STORAGE_PLAYER_NAME, inp.value); } catch {}
        }
      });
    });

    // 5 Goti Model Selector Cards
    const previewColor = activeSeats.find((c) => this.lobbyConfig.seatRoles[c] === 'human') || 'blue';
    this.pawnModelsGrid.innerHTML = PAWN_MODELS.map((model) => `
      <button type="button" class="pawn-model-btn ${this.lobbyConfig.pawnModel === model ? 'active' : ''}" data-pawn-model="${model}">
        ${buildPawnPreviewHtml(previewColor, model)}
        <span class="pawn-model-lbl">${PAWN_MODEL_META[model].label}</span>
      </button>
    `).join('');

    this.pawnModelsGrid.querySelectorAll('[data-pawn-model]').forEach((btn) => {
      btn.addEventListener('click', () => {
        this.lobbyConfig.pawnModel = btn.dataset.pawnModel;
        try { localStorage.setItem(STORAGE_PAWN_MODEL, this.lobbyConfig.pawnModel); } catch {}
        this.renderLobby();
      });
    });

    this.chkQuickRule.checked = Boolean(this.lobbyConfig.quickRules || this.lobbyConfig.mode === 'quick');
    this.renderLobbyPairingChip();
  }

  renderLobbyPairingChip() {
    this.lobbyCodeValue.textContent = this.hostCodeRevealedOnLobby
      ? formatPairingCode(this.hostCode)
      : '••• •••';
    this.btnLobbyToggleCode.textContent = this.hostCodeRevealedOnLobby ? 'Hide' : 'Show';

    const remoteLive = this.remotePeerSeenAt && (Date.now() - this.remotePeerSeenAt < 35000);
    this.lobbyRelayDot.classList.toggle('online', this.hostRelayStatus.online);
    this.lobbyRelayText.textContent = remoteLive
      ? 'Remote Connected'
      : this.hostRelayStatus.online
        ? 'Relay Ready'
        : 'Offline Ready';
  }

  escapeAttr(str) {
    return String(str).replace(/"/g, '&quot;').replace(/</g, '&lt;');
  }

  // ================= ONLINE MULTIPLAYER ROOM (INTEROP WITH ANDROID APK) =================

  getInviteUrl() {
    const base = window.location.protocol.startsWith('http')
      ? `${window.location.origin}${window.location.pathname}`
      : 'https://usae4544-art.github.io/ludo-king-remote/';
    return `${base}?room=${this.onlineState.roomCode}`;
  }

  shareOnlineInviteLink() {
    const url = this.getInviteUrl();
    const text = `Aao mere saath Ludo King khelo! 👑🎲\nRoom Code: ${this.onlineState.roomCode}\nDirect Play Link: ${url}`;
    if (navigator.share) {
      navigator.share({ title: 'Ludo King Room Invite', text, url }).catch(() => {
        this.copyText(url, 'Invite Link copied!');
      });
    } else {
      this.copyText(url, 'Invite Link copied!');
    }
  }

  renderOnlineLobby() {
    const os = this.onlineState;
    this.onlineNameInput.value = os.playerName || '';
    document.getElementById('tabOnlineCreate').classList.toggle('active', os.tab === 'create');
    document.getElementById('tabOnlineJoin').classList.toggle('active', os.tab === 'join');
    this.onlineCreateOpts.classList.toggle('hidden', os.tab !== 'create');
    this.onlineJoinOpts.classList.toggle('hidden', os.tab !== 'join');

    document.querySelectorAll('[data-ocount]').forEach((btn) => {
      btn.classList.toggle('active', Number(btn.dataset.ocount) === os.targetCount);
    });

    this.onlineSetupCard.classList.toggle('hidden', os.inRoom);
    this.onlineRoomCard.classList.toggle('hidden', !os.inRoom);

    if (os.inRoom) {
      this.onlineCodeShow.textContent = formatPairingCode(os.roomCode);
      this.onlineInviteUrlEl.textContent = this.getInviteUrl();
      this.onlineStatusMsgEl.textContent = os.statusMsg;
      this.renderOnlineMembersList();
      this.renderOnlineLobbyControls();
      this.btnOnlineStartMatch.classList.toggle('hidden', !os.isHost);
      this.btnOnlineStartMatch.disabled = os.members.length < 2;
      this.btnOnlineStartMatch.textContent = os.members.length >= 2
        ? 'START ONLINE MATCH'
        : 'WAITING FOR FRIENDS...';
    } else {
      this.onlineErrorEl.textContent = os.errorMsg || '';
      const joinBtn = document.getElementById('btnJoinOnlineRoom');
      joinBtn.disabled = os.connecting;
      joinBtn.textContent = os.connecting ? 'JOINING ROOM...' : 'JOIN & PLAY';
    }
  }

  renderOnlineMembersList() {
    const os = this.onlineState;
    const selfId = this.onlineRelay?.selfId || '';
    const existingRows = new Map();
    this.onlineMembersList.querySelectorAll('[data-member-peer]').forEach((row) => {
      existingRows.set(row.dataset.memberPeer, row);
    });

    const keepIds = new Set(os.members.map((m) => m.peerId));
    for (const [pid, row] of existingRows.entries()) {
      if (!keepIds.has(pid)) row.remove();
    }

    os.members.forEach((m) => {
      let row = existingRows.get(m.peerId);
      if (!row) {
        row = document.createElement('div');
        row.className = 'online-member-row';
        row.dataset.memberPeer = m.peerId;
        row.innerHTML = `
          <div class="om-media-pip" title="Tap to zoom video"></div>
          <div class="om-info">
            <div class="om-name"></div>
            <div class="om-tag"></div>
          </div>
          <div class="om-av-badges"></div>
        `;
        row.querySelector('.om-media-pip').addEventListener('click', () => {
          this.openVideoZoomForColor(row.dataset.memberColor);
        });
      }
      row.dataset.memberColor = m.color;
      this.onlineMembersList.appendChild(row);

      const isSelf = m.peerId === selfId || m.color === os.myColor;
      const media = isSelf
        ? { micOn: os.micEnabled, camOn: os.camEnabled }
        : (os.peerMedia[m.color] || { micOn: true, camOn: true });

      const nameEl = row.querySelector('.om-name');
      const tagEl = row.querySelector('.om-tag');
      const badgesEl = row.querySelector('.om-av-badges');
      const pipEl = row.querySelector('.om-media-pip');

      nameEl.textContent = m.name;
      tagEl.innerHTML = `<span class="name-dot inline-dot" style="background:${COLOR_META[m.color]?.hex || '#fff'}"></span> ${m.color.toUpperCase()}${m.isHost ? ' • HOST' : isSelf ? ' • YOU' : ''}`;
      badgesEl.textContent = `${media.micOn ? '🎤' : '🔇'} ${media.camOn ? '📹' : '🚫'}`;

      const vidEl = media.camOn ? this.getLiveVideoElForPeer(m.peerId) : null;
      pipEl.style.borderColor = COLOR_META[m.color]?.hex || '#fff';
      if (vidEl) {
        if (pipEl.firstElementChild !== vidEl) {
          pipEl.innerHTML = '';
          pipEl.appendChild(vidEl);
        }
        if (vidEl.paused) vidEl.play?.().catch(() => {});
      } else if (isSelf && this.avatarDataUrl) {
        if (!pipEl.firstElementChild || pipEl.firstElementChild.tagName !== 'IMG') {
          pipEl.innerHTML = `<img src="${this.avatarDataUrl}" class="om-pip-img" alt="avatar" />`;
        }
      } else {
        const ch = (m.name || m.color || '?')[0].toUpperCase();
        if (pipEl.childElementCount > 0 || pipEl.textContent !== ch) {
          pipEl.textContent = ch;
        }
      }
    });
  }

  renderOnlineLobbyControls() {
    const os = this.onlineState;
    if (this.btnOnlineLobbyMic) {
      this.btnOnlineLobbyMic.textContent = os.micEnabled ? '🎤 Mic ON' : '🔇 Mic OFF';
      this.btnOnlineLobbyMic.classList.toggle('on', os.micEnabled);
      this.btnOnlineLobbyMic.classList.toggle('off', !os.micEnabled);
    }
    if (this.btnOnlineLobbyCam) {
      this.btnOnlineLobbyCam.textContent = os.camEnabled ? '📷 Cam ON' : '🚫 Cam OFF';
      this.btnOnlineLobbyCam.classList.toggle('on', os.camEnabled);
      this.btnOnlineLobbyCam.classList.toggle('off', !os.camEnabled);
    }
    if (this.btnOnlineLobbyFlip) {
      this.btnOnlineLobbyFlip.disabled = !os.camEnabled;
      this.btnOnlineLobbyFlip.classList.toggle('dimmed', !os.camEnabled);
    }
    if (this.btnOnlineLobbyAudioUnlock) {
      this.btnOnlineLobbyAudioUnlock.classList.toggle('hidden', !os.audioBlocked);
    }
  }

  syncPeerVideoEl(peerId, stream, isSelf) {
    if (!peerId) return;
    let vidEl = this.peerVideoEls.get(peerId);
    if (!vidEl) {
      vidEl = document.createElement('video');
      vidEl.autoplay = true;
      vidEl.playsInline = true;
      vidEl.muted = true; // Remote audio is always played cleanly through persistent #rtcAudioSinks
      vidEl.className = 'pip-video-el';
      this.peerVideoEls.set(peerId, vidEl);
    }
    vidEl.classList.toggle('cam-mirror', Boolean(isSelf && this.onlineState.frontCamera));
    vidEl.srcObject = stream || null;
    if (stream && vidEl.paused) {
      vidEl.play?.().catch(() => {});
    }
  }

  getLiveVideoElForPeer(peerId) {
    const vidEl = this.peerVideoEls.get(peerId);
    if (!vidEl || !vidEl.srcObject) return null;
    const tracks = vidEl.srcObject.getVideoTracks?.() || [];
    if (!tracks.some((t) => t.readyState === 'live')) return null;
    return vidEl;
  }

  buildPeerVideoMap() {
    const map = {};
    for (const m of this.onlineState.members) {
      const v = this.getLiveVideoElForPeer(m.peerId);
      if (v) map[m.color] = v;
    }
    return map;
  }

  async startLocalMediaPrompt() {
    sound.unlock?.();
    const res = await this.rtcMesh.acquireLocalMedia({
      wantMic: this.onlineState.micEnabled,
      wantCam: this.onlineState.camEnabled,
    });
    if (!res.hasMic && !res.hasCam && res.error) {
      this.showToast('Camera/Mic allow nahi hai — aap abhi bhi dost ki voice aur video dekh/sun sakte hain.');
    } else if (res.hasMic && !res.hasCam && this.onlineState.camEnabled) {
      this.showToast('Mic ON ✓ (Camera nahi mila ya permission off hai)');
    }
  }

  applyLocalMediaStatus(status = {}) {
    const os = this.onlineState;
    os.hasMic = Boolean(status.hasMic);
    os.hasCam = Boolean(status.hasCam);
    os.micEnabled = Boolean(status.micOn);
    os.camEnabled = Boolean(status.camOn);
    if (status.facingMode) {
      os.frontCamera = status.facingMode === 'user';
    }
    const selfId = this.onlineRelay?.selfId;
    if (selfId) {
      const selfVid = this.peerVideoEls.get(selfId);
      if (selfVid) selfVid.classList.toggle('cam-mirror', Boolean(os.frontCamera));
    }
    this.broadcastMyMediaState();
    if (this.view === 'online') this.renderOnlineLobby();
    if (this.view === 'board' && this.matchState?.mode === 'online') this.refreshBoardUi();
    if (!this.modalVideoZoom.classList.contains('hidden')) this.renderVideoZoomModal();
  }

  async toggleOnlineMic() {
    sound.unlock?.();
    this.rtcMesh.unlockAudioPlayback();
    triggerHaptic(12);
    const want = !this.onlineState.micEnabled;
    const st = await this.rtcMesh.setMicEnabled(want);
    if (want && !st.hasMic) {
      this.showToast('Mic permission allow karein browser settings se');
    }
  }

  async toggleOnlineCam() {
    sound.unlock?.();
    this.rtcMesh.unlockAudioPlayback();
    triggerHaptic(12);
    const want = !this.onlineState.camEnabled;
    const st = await this.rtcMesh.setCamEnabled(want);
    if (want && !st.hasCam) {
      this.showToast('Camera permission allow karein browser settings se');
    }
  }

  async flipOnlineCam() {
    triggerHaptic(10);
    await this.rtcMesh.flipCamera();
  }

  unlockOnlineAudio() {
    sound.unlock?.();
    this.rtcMesh.unlockAudioPlayback();
    this.showToast('Friend Voice Enabled ✓');
  }

  broadcastMyMediaState() {
    if (!this.onlineRelay || !this.onlineState.inRoom) return;
    this.onlineRelay.send({
      type: 'ONLINE_MEDIA_STATE',
      color: this.onlineState.myColor,
      peerId: this.onlineRelay.selfId,
      micOn: this.onlineState.micEnabled,
      camOn: this.onlineState.camEnabled,
    });
  }

  ensureOnlineRtcActive() {
    if (!this.onlineRelay || !this.onlineState.inRoom) return;
    const peerIds = this.onlineState.members.map((m) => m.peerId).filter(Boolean);
    if (peerIds.length < 2) return;
    this.rtcMesh.start({
      selfPeerId: this.onlineRelay.selfId,
      peerIds,
      micOn: this.onlineState.micEnabled,
      camOn: this.onlineState.camEnabled,
    });
  }

  openVideoZoomForColor(color) {
    if (!this.onlineState.inRoom && this.matchState?.mode !== 'online') return;
    if (!color) return;
    this.onlineState.zoomColor = color;
    this.renderVideoZoomModal();
    this.modalVideoZoom.classList.remove('hidden');
  }

  closeVideoZoomModal() {
    this.onlineState.zoomColor = null;
    this.videoZoomStage.innerHTML = '';
    this.modalVideoZoom.classList.add('hidden');
  }

  renderVideoZoomModal() {
    const color = this.onlineState.zoomColor;
    if (!color) return;
    const member = this.onlineState.members.find((m) => m.color === color);
    if (!member) return;
    const selfId = this.onlineRelay?.selfId || '';
    const isSelf = member.peerId === selfId || member.color === this.onlineState.myColor;
    const media = isSelf
      ? { micOn: this.onlineState.micEnabled, camOn: this.onlineState.camEnabled }
      : (this.onlineState.peerMedia[color] || { micOn: true, camOn: true });

    this.videoZoomTitle.textContent = `📹 ${member.name} (${color.toUpperCase()})`;
    this.videoZoomStatus.textContent = `${media.micOn ? '🎤 Voice ON' : '🔇 Mic Muted'} • ${media.camOn ? '📷 Camera ON' : '🚫 Camera OFF'}`;

    const stream = isSelf
      ? this.rtcMesh.getLocalPreviewStream()
      : this.rtcMesh.getRemoteStream(member.peerId);
    const hasLiveVid = media.camOn && stream && (stream.getVideoTracks?.() || []).some((t) => t.readyState === 'live');

    if (hasLiveVid) {
      let vid = this.videoZoomStage.querySelector('video');
      if (!vid) {
        vid = document.createElement('video');
        vid.autoplay = true;
        vid.playsInline = true;
        vid.muted = true;
        vid.className = 'video-zoom-player';
        this.videoZoomStage.innerHTML = '';
        this.videoZoomStage.appendChild(vid);
      }
      vid.classList.toggle('cam-mirror', Boolean(isSelf && this.onlineState.frontCamera));
      if (vid.srcObject !== stream) vid.srcObject = stream;
      if (vid.paused) vid.play?.().catch(() => {});
    } else {
      this.videoZoomStage.innerHTML = `<div class="video-zoom-fallback" style="background:${COLOR_META[color]?.hex || '#1e40af'}"><span>${this.escapeAttr(member.name[0]?.toUpperCase() || '?')}</span></div>`;
    }
  }

  createOnlineRoom() {
    this.leaveOnlineRoom();
    const code = generatePairingCode();
    const myName = (this.onlineState.playerName || 'Host').trim().slice(0, 14) || 'Host';
    const firstColor = getDefaultActiveColors(this.onlineState.targetCount)[0];

    const relay = createRelayClient({
      role: 'host',
      code,
      topicPrefix: 'ludoking-online-v1',
      onMessage: (msg) => this.handleOnlineHostMsg(msg),
    });
    this.onlineRelay = relay;

    const hostMember = {
      peerId: relay.selfId,
      name: myName,
      color: firstColor,
      isHost: true,
    };

    Object.assign(this.onlineState, {
      isHost: true,
      inRoom: true,
      connecting: false,
      roomCode: code,
      myColor: firstColor,
      members: [hostMember],
      statusMsg: `Room ready! Link share karein ya code ${code} dein.`,
      errorMsg: '',
      chatMessages: [],
      unreadChat: 0,
      micEnabled: true,
      camEnabled: true,
      peerMedia: {},
    });

    this.startLocalMediaPrompt();
    this.broadcastOnlineLobby();
    this.renderOnlineLobby();
  }

  joinOnlineRoom() {
    const clean = normalizePairingCode(this.onlineJoinCodeInput.value || this.onlineState.joinCode);
    if (clean.length !== 6) {
      this.onlineState.errorMsg = '6 digits ka sahi Room Code daalein.';
      this.renderOnlineLobby();
      return;
    }
    this.leaveOnlineRoom();
    const myName = (this.onlineState.playerName || 'Friend').trim().slice(0, 14) || 'Friend';
    this.onlineState.isHost = false;
    this.onlineState.roomCode = clean;
    this.onlineState.connecting = true;
    this.onlineState.inRoom = false;
    this.onlineState.errorMsg = '';
    this.onlineState.micEnabled = true;
    this.onlineState.camEnabled = true;
    this.onlineState.peerMedia = {};
    this.renderOnlineLobby();

    const relay = createRelayClient({
      role: 'remote',
      code: clean,
      topicPrefix: 'ludoking-online-v1',
      onStatusChange: (status) => {
        if (status.online && !this.onlineState.inRoom) {
          relay.send({ type: 'ONLINE_JOIN', name: myName });
        }
      },
      onMessage: (msg) => this.handleOnlineGuestMsg(msg),
    });
    this.onlineRelay = relay;
    this.startLocalMediaPrompt();

    relay.send({ type: 'ONLINE_JOIN', name: myName });
    this.onlineJoinTimer = setInterval(() => {
      if (!this.onlineState.inRoom && this.onlineRelay) {
        this.onlineRelay.send({ type: 'ONLINE_JOIN', name: myName });
      }
    }, 1100);

    this.onlineConnectTimeout = setTimeout(() => {
      if (!this.onlineState.inRoom) {
        this.leaveOnlineRoom();
        this.onlineState.errorMsg = 'Room nahi mila! Check karein ki Host online hai aur yahi Room Code active hai.';
        this.renderOnlineLobby();
      }
    }, 11000);
  }

  broadcastOnlineLobby() {
    if (!this.onlineRelay || !this.onlineState.isHost) return;
    this.onlineRelay.send({
      type: 'ONLINE_LOBBY',
      roomCode: this.onlineState.roomCode,
      targetCount: this.onlineState.targetCount,
      quickMode: this.onlineState.quickMode,
      members: this.onlineState.members,
    });
  }

  handleOnlineHostMsg(msg) {
    const senderId = msg.senderId || '';
    if (msg.type === 'ONLINE_JOIN' && this.onlineState.inRoom && this.onlineState.isHost) {
      const existing = this.onlineState.members.find((m) => m.peerId === senderId);
      if (existing) {
        this.broadcastOnlineLobby();
        this.broadcastMyMediaState();
        this.ensureOnlineRtcActive();
        if (this.matchState?.mode === 'online') this.broadcastOnlineMatch();
        return;
      }
      const allowed = getDefaultActiveColors(this.onlineState.targetCount);
      const taken = new Set(this.onlineState.members.map((m) => m.color));
      const freeColor = allowed.find((c) => !taken.has(c));
      if (!freeColor) return;

      const guestName = String(msg.name || 'Friend').trim().slice(0, 14) || 'Friend';
      this.onlineState.members = [
        ...this.onlineState.members,
        { peerId: senderId, name: guestName, color: freeColor, isHost: false },
      ];
      this.onlineState.statusMsg = `${guestName} (${freeColor.toUpperCase()}) joined!`;
      this.broadcastOnlineLobby();
      this.broadcastMyMediaState();
      this.ensureOnlineRtcActive();
      this.renderOnlineLobby();
      return;
    }

    if (msg.type === 'ONLINE_CHAT') {
      this.handleIncomingChat(msg);
      this.onlineRelay?.send(msg);
      return;
    }

    if (msg.type === 'ONLINE_MEDIA_STATE') {
      const color = msg.color;
      if (COLORS.includes(color) && color !== this.onlineState.myColor) {
        this.onlineState.peerMedia[color] = {
          micOn: msg.micOn !== false,
          camOn: msg.camOn !== false,
        };
        if (this.view === 'online') this.renderOnlineLobby();
        if (this.view === 'board' && this.matchState?.mode === 'online') this.refreshBoardUi();
        if (!this.modalVideoZoom.classList.contains('hidden')) this.renderVideoZoomModal();
      }
      this.onlineRelay?.send(msg);
      return;
    }

    if (msg.type === 'RTC_SIGNAL') {
      const toPeerId = String(msg.toPeerId || '');
      const fromPeerId = String(msg.fromPeerId || senderId || '');
      const myId = this.onlineRelay?.selfId || '';
      if (toPeerId && toPeerId === myId) {
        if (fromPeerId && msg.payload) {
          this.rtcMesh.handleSignal(fromPeerId, msg.signalKind, msg.payload);
        }
      } else if (toPeerId) {
        this.onlineRelay?.send(msg);
      }
      return;
    }

    if (!this.matchState || this.matchState.mode !== 'online') return;

    if (msg.type === 'ONLINE_ROLL') {
      const turnId = Number(msg.turnId);
      const color = msg.color;
      if (
        this.matchState.turnId === turnId &&
        this.matchState.phase === 'ROLL' &&
        getCurrentColor(this.matchState) === color
      ) {
        this.executeDiceRoll(color);
      }
    } else if (msg.type === 'ONLINE_MOVE') {
      const turnId = Number(msg.turnId);
      const color = msg.color;
      const tokenIdx = Number(msg.tokenIdx);
      if (
        this.matchState.turnId === turnId &&
        this.matchState.phase === 'SELECT' &&
        getCurrentColor(this.matchState) === color
      ) {
        const move = this.legalMoves.find((m) => m.tokenIdx === tokenIdx);
        if (move) {
          clearTimeout(this.aiTimer);
          this.performAnimatedMove(color, move);
        }
      }
    }
  }

  handleOnlineGuestMsg(msg) {
    if (msg.type === 'ONLINE_LOBBY') {
      clearTimeout(this.onlineConnectTimeout);
      clearInterval(this.onlineJoinTimer);
      const wasInRoom = this.onlineState.inRoom;
      const members = Array.isArray(msg.members) ? msg.members : [];
      const selfId = this.onlineRelay?.selfId || '';
      const mine = members.find((m) => m.peerId === selfId);
      Object.assign(this.onlineState, {
        connecting: false,
        inRoom: true,
        myColor: mine?.color || this.onlineState.myColor,
        targetCount: msg.targetCount || this.onlineState.targetCount,
        quickMode: Boolean(msg.quickMode),
        members,
        statusMsg: `Room ${this.onlineState.roomCode} me connected! Host ke start karne ka wait karein`,
        errorMsg: '',
      });
      this.ensureOnlineRtcActive();
      if (!wasInRoom) this.broadcastMyMediaState();
      if (this.view === 'online') this.renderOnlineLobby();
      return;
    }

    if (msg.type === 'ONLINE_CHAT') {
      this.handleIncomingChat(msg);
      return;
    }

    if (msg.type === 'ONLINE_MEDIA_STATE') {
      const color = msg.color;
      if (COLORS.includes(color) && color !== this.onlineState.myColor) {
        this.onlineState.peerMedia[color] = {
          micOn: msg.micOn !== false,
          camOn: msg.camOn !== false,
        };
        if (this.view === 'online') this.renderOnlineLobby();
        if (this.view === 'board' && this.matchState?.mode === 'online') this.refreshBoardUi();
        if (!this.modalVideoZoom.classList.contains('hidden')) this.renderVideoZoomModal();
      }
      return;
    }

    if (msg.type === 'RTC_SIGNAL') {
      const toPeerId = String(msg.toPeerId || '');
      const fromPeerId = String(msg.fromPeerId || '');
      const myId = this.onlineRelay?.selfId || '';
      if (toPeerId && toPeerId === myId && fromPeerId && msg.payload) {
        this.rtcMesh.handleSignal(fromPeerId, msg.signalKind, msg.payload);
      }
      return;
    }

    if (msg.type === 'ONLINE_MATCH_STATE') {
      clearTimeout(this.onlineConnectTimeout);
      clearInterval(this.onlineJoinTimer);
      const myColor = this.onlineState.myColor;
      const activeColors = msg.activeColors || [];
      if (activeColors.length === 0) return;

      const prevPhase = this.matchState?.phase;
      const nextState = {
        matchId: msg.matchId || 'online',
        mode: 'online',
        playerCount: activeColors.length,
        activeColors,
        humanColor: myColor,
        threeSixesRule: msg.threeSixesRule !== false,
        quickWinTargetCount: msg.quickWinTargetCount || 4,
        players: msg.players || {},
        tokens: msg.tokens || {},
        currentIdx: msg.currentIdx || 0,
        turnId: msg.turnId || 1,
        phase: String(msg.phase || 'ROLL').toUpperCase(),
        diceValue: msg.diceValue ?? null,
        riggedDice: null,
        consecutiveSixes: msg.consecutiveSixes || 0,
        winners: msg.winners || [],
        lastEvent: { message: msg.statusMessage || 'Online Match' },
      };

      // Normalize players map cleanly
      for (const c of COLORS) {
        if (!nextState.players[c]) {
          nextState.players[c] = { color: c, active: activeColors.includes(c), isAi: false, name: c.toUpperCase(), rank: null };
        } else {
          nextState.players[c].color = c;
        }
        if (!nextState.tokens[c]) nextState.tokens[c] = [];
      }

      this.matchState = nextState;
      const curCol = getCurrentColor(nextState);
      this.legalMoves = (nextState.phase === 'SELECT' && curCol === myColor && nextState.diceValue)
        ? getLegalMoves(nextState, myColor, nextState.diceValue)
        : [];

      if (prevPhase && prevPhase !== 'ROLLING' && nextState.phase === 'ROLLING') {
        sound.playDiceRoll();
        this.boardUi.animateDice(curCol);
      } else if (prevPhase === 'ROLLING' && nextState.phase !== 'ROLLING' && nextState.diceValue) {
        this.boardUi.stopDiceAnimation(curCol, nextState.diceValue);
      }
      if (nextState.phase === 'FINISHED' && prevPhase !== 'FINISHED') {
        sound.playVictory();
        this.showWinnerModal();
      }

      if (this.view !== 'board') {
        this.boardUi.ensureTokens(nextState, this.avatarDataUrl);
        this.switchView('board');
      }
      this.ensureOnlineRtcActive();
      this.refreshBoardUi();
    }
  }

  startOnlineMatch() {
    if (!this.onlineState.isHost || this.onlineState.members.length < 2) {
      this.showToast('Kam se kam 2 players join hone chahiye.');
      return;
    }
    const activeColors = this.onlineState.members.map((m) => m.color);
    const names = {};
    this.onlineState.members.forEach((m) => { names[m.color] = m.name; });

    this.matchState = createMatch({
      mode: 'online',
      playerCount: activeColors.length,
      activeColors,
      humanColor: this.onlineState.myColor,
      names,
      threeSixesRule: this.lobbyConfig.threeSixesRule,
      quickRules: this.onlineState.quickMode,
    });
    this.legalMoves = [];
    this.boardUi.ensureTokens(this.matchState, this.avatarDataUrl);
    this.refreshBoardUi();
    this.switchView('board');
    this.broadcastOnlineMatch();
    this.broadcastHostState();
    this.ensureOnlineRtcActive();
  }

  broadcastOnlineMatch() {
    if (!this.onlineRelay || !this.onlineState.isHost || !this.matchState || this.matchState.mode !== 'online') return;
    const m = this.matchState;
    this.onlineRelay.send({
      type: 'ONLINE_MATCH_STATE',
      matchId: m.matchId,
      quickWinTargetCount: m.quickWinTargetCount,
      threeSixesRule: m.threeSixesRule,
      currentIdx: m.currentIdx,
      turnId: m.turnId,
      phase: m.phase.toUpperCase(),
      consecutiveSixes: m.consecutiveSixes,
      statusMessage: m.lastEvent?.message || '',
      lastReachedHome: Boolean(m.lastEvent?.reachedHome),
      diceValue: m.diceValue,
      activeColors: m.activeColors,
      winners: m.winners,
      players: m.players,
      tokens: m.tokens,
    });
  }

  leaveOnlineRoom() {
    clearInterval(this.onlineJoinTimer);
    clearTimeout(this.onlineConnectTimeout);
    this.rtcMesh.stop();
    for (const vidEl of this.peerVideoEls.values()) {
      try { vidEl.srcObject = null; vidEl.remove?.(); } catch {}
    }
    this.peerVideoEls.clear();
    if (this.onlineMembersList) {
      this.onlineMembersList.innerHTML = '';
    }
    this.closeVideoZoomModal();
    if (this.onlineRelay) {
      this.onlineRelay.close();
      this.onlineRelay = null;
    }
    this.seenChatIds.clear();
    Object.assign(this.onlineState, {
      inRoom: false,
      connecting: false,
      roomCode: '',
      members: [],
      errorMsg: '',
      chatMessages: [],
      unreadChat: 0,
      chatOpen: false,
      hasMic: false,
      hasCam: false,
      peerMedia: {},
      audioBlocked: false,
      zoomColor: null,
    });
  }

  // ================= CHAT =================

  openChatModal() {
    this.onlineState.chatOpen = true;
    this.onlineState.unreadChat = 0;
    this.renderChatLog();
    this.modalChat.classList.remove('hidden');
    if (this.matchState) this.refreshBoardUi();
  }

  closeChatModal() {
    this.onlineState.chatOpen = false;
    this.modalChat.classList.add('hidden');
  }

  sendOnlineChat(rawText) {
    const text = String(rawText || '').trim().slice(0, 120);
    if (!text || !this.onlineRelay) return;
    const chatId = `chat_${this.onlineRelay.selfId}_${Date.now().toString(36)}`;
    const payload = {
      type: 'ONLINE_CHAT',
      chatId,
      senderPeerId: this.onlineRelay.selfId,
      senderName: (this.onlineState.playerName || 'Player').trim().slice(0, 14),
      senderColor: this.onlineState.myColor,
      text,
      chatTs: Date.now(),
    };
    this.handleIncomingChat(payload);
    this.onlineRelay.send(payload);
  }

  handleIncomingChat(msg) {
    const chatId = msg.chatId;
    if (!chatId || this.seenChatIds.has(chatId)) return;
    this.seenChatIds.add(chatId);

    const color = COLORS.includes(msg.senderColor) ? msg.senderColor : 'blue';
    const name = String(msg.senderName || color.toUpperCase()).slice(0, 14);
    const text = String(msg.text || '').slice(0, 120);
    if (!text) return;

    this.onlineState.chatMessages.push({ id: chatId, color, name, text });
    if (this.onlineState.chatMessages.length > 60) this.onlineState.chatMessages.shift();

    if (this.onlineState.chatOpen) {
      this.renderChatLog();
    } else {
      this.onlineState.unreadChat += 1;
      sound.playRemoteTap();
      if (this.matchState) this.refreshBoardUi();
    }

    if (this.view === 'board' && this.matchState?.mode === 'online') {
      this.boardUi.showChatBubble(color, name, text);
    }
  }

  renderChatLog() {
    const myCol = this.onlineState.myColor;
    if (this.onlineState.chatMessages.length === 0) {
      this.chatLogEl.innerHTML = '<div class="chat-empty">Abhi koi message nahi hai — Hi bhejein!</div>';
      return;
    }
    this.chatLogEl.innerHTML = this.onlineState.chatMessages.map((m) => `
      <div class="chat-row ${m.color === myCol ? 'mine' : ''}">
        <div class="chat-msg-card" style="border-color:${COLOR_META[m.color].hex}">
          <div class="chat-sender" style="color:${COLOR_META[m.color].light}">${this.escapeAttr(m.name)}</div>
          <div class="chat-txt">${this.escapeAttr(m.text)}</div>
        </div>
      </div>
    `).join('');
    this.chatLogEl.scrollTop = this.chatLogEl.scrollHeight;
  }

  // ================= HOST REMOTE RELAY =================

  startHostRelay() {
    if (this.hostRelay) {
      this.hostRelay.close();
      this.hostRelay = null;
    }
    this.hostRelay = createRelayClient({
      role: 'host',
      code: this.hostCode,
      topicPrefix: 'ludoking-antigem-v1',
      onStatusChange: (status) => {
        this.hostRelayStatus = status;
        this.renderLobbyPairingChip();
        if (!this.modalPairing.classList.contains('hidden')) {
          this.renderPairingModal();
        }
      },
      onMessage: (msg) => this.handleHostIncoming(msg),
    });
  }

  buildHostSyncPayload() {
    if (!this.matchState) {
      return { type: 'SYNC_STATE', inMatch: false, code: this.hostCode };
    }
    return {
      type: 'SYNC_STATE',
      inMatch: true,
      matchId: this.matchState.matchId,
      mode: this.matchState.mode,
      playerCount: this.matchState.playerCount,
      activeColors: this.matchState.activeColors,
      currentColor: getCurrentColor(this.matchState),
      phase: this.matchState.phase,
      turnId: this.matchState.turnId,
      riggedValue: this.matchState.riggedDice,
      diceValue: this.matchState.diceValue,
      statusMessage: this.matchState.lastEvent?.message || '',
      tokens: this.matchState.tokens,
    };
  }

  broadcastHostState() {
    if (!this.hostRelay) return;
    this.hostRelay.send(this.buildHostSyncPayload());
  }

  handleHostIncoming(msg) {
    if (msg.type === 'HELLO' || msg.type === 'PING') {
      this.remotePeerSeenAt = Date.now();
      this.broadcastHostState();
      this.renderLobbyPairingChip();
      if (!this.modalPairing.classList.contains('hidden')) {
        this.renderPairingModal();
      }
      return;
    }

    if (msg.type === 'SET_DICE' && this.matchState) {
      this.remotePeerSeenAt = Date.now();
      const res = applyRemoteDiceOverride(
        this.matchState,
        Number(msg.turnId),
        Number(msg.value),
        msg.color || null
      );
      if (res.accepted) {
        this.matchState = res.state;
        this.broadcastHostState();
      }
    }
  }

  openPairingModal() {
    this.renderPairingModal();
    this.modalPairing.classList.remove('hidden');
  }

  renderPairingModal() {
    this.pairingCodeDisplay.textContent = formatPairingCode(this.hostCode);
    const connected = this.remotePeerSeenAt && (Date.now() - this.remotePeerSeenAt < 35000);
    this.pairingStatusText.textContent = connected
      ? 'Remote Connected ✓ (Live)'
      : 'Waiting for Phone 2...';
    this.pairingStatusText.classList.toggle('connected', Boolean(connected));
    const list = this.hostRelayStatus.transports;
    this.pairingRelayBadge.textContent = list.length > 0
      ? `Online (${list.join(' + ')})`
      : 'Offline LAN Ready';
  }

  // ================= GAMEPLAY & ANIMATIONS =================

  openSettingsModal() {
    this.updateSettingsModalText();
    this.modalSettings.classList.remove('hidden');
  }

  updateSettingsModalText() {
    document.getElementById('btnSettingsSound').textContent = this.soundMuted
      ? '🔇 Sound: OFF'
      : '🔊 Sound: ON';
  }

  refreshBoardUi(overrideItem = null) {
    if (!this.matchState) return;
    this.boardUi.update(this.matchState, this.legalMoves, overrideItem, {
      soundMuted: this.soundMuted,
      onlineMyColor: this.matchState.mode === 'online' ? this.onlineState.myColor : null,
      unreadChat: this.onlineState.unreadChat,
      avatarDataUrl: this.avatarDataUrl,
      pawnModel: this.lobbyConfig.pawnModel,
      myMedia: {
        micOn: this.onlineState.micEnabled,
        camOn: this.onlineState.camEnabled,
      },
      peerMedia: this.onlineState.peerMedia,
      peerVideoMap: this.buildPeerVideoMap(),
      audioBlocked: this.onlineState.audioBlocked,
    });
  }

  startMatch() {
    clearTimeout(this.aiTimer);
    clearTimeout(this.rollTimer);
    this.isAnimatingMove = false;
    this.legalMoves = [];
    this.leaveOnlineRoom();

    const customActive = getDefaultActiveColors(4).filter((c) => (this.lobbyConfig.seatRoles[c] || 'off') !== 'off');
    const activeColors = customActive.length >= 2 ? customActive : getDefaultActiveColors(this.lobbyConfig.playerCount);
    const aiColors = activeColors.filter((c) => this.lobbyConfig.seatRoles[c] === 'ai');
    const resolvedHuman = activeColors.find((c) => !aiColors.includes(c)) || this.lobbyConfig.humanColor;

    this.matchState = createMatch({
      mode: this.lobbyConfig.mode,
      difficulty: this.lobbyConfig.difficulty,
      playerCount: activeColors.length,
      activeColors,
      humanColor: resolvedHuman,
      aiColors,
      threeSixesRule: this.lobbyConfig.threeSixesRule,
      quickWithBots: aiColors.length > 0 || this.lobbyConfig.quickWithBots,
      quickRules: Boolean(this.lobbyConfig.quickRules || this.lobbyConfig.mode === 'quick'),
      names: this.lobbyConfig.names,
    });

    this.boardUi.ensureTokens(this.matchState, this.avatarDataUrl, this.lobbyConfig.pawnModel);
    this.refreshBoardUi();
    this.switchView('board');
    this.broadcastHostState();
    this.scheduleAiIfNeeded();
  }

  exitMatchToLobby() {
    clearTimeout(this.aiTimer);
    clearTimeout(this.rollTimer);
    this.isAnimatingMove = false;
    this.matchState = null;
    this.legalMoves = [];
    this.leaveOnlineRoom();
    this.switchView('lobby');
    this.renderLobby();
    this.broadcastHostState();
  }

  handleDiceClick(color) {
    if (!this.matchState || this.isAnimatingMove) return;
    if (this.matchState.phase !== 'ROLL') return;
    const current = getCurrentColor(this.matchState);
    if (color !== current || this.matchState.players[current].isAi) return;

    if (this.matchState.mode === 'online') {
      if (color !== this.onlineState.myColor) return;
      if (!this.onlineState.isHost) {
        this.matchState = { ...this.matchState, phase: 'ROLLING' };
        this.refreshBoardUi();
        this.boardUi.animateDice(color);
        sound.playDiceRoll();
        triggerHaptic(15);
        this.onlineRelay?.send({
          type: 'ONLINE_ROLL',
          turnId: this.matchState.turnId,
          color,
        });
        return;
      }
    }

    this.executeDiceRoll(current);
  }

  executeDiceRoll(color) {
    clearTimeout(this.rollTimer);
    this.matchState = { ...this.matchState, phase: 'ROLLING' };
    this.refreshBoardUi();
    this.boardUi.animateDice(color);
    sound.playDiceRoll();
    triggerHaptic(15);
    this.broadcastHostState();
    this.broadcastOnlineMatch();

    this.rollTimer = setTimeout(() => {
      if (!this.matchState || this.matchState.phase !== 'ROLLING') return;
      const result = resolveDiceRoll(this.matchState);
      this.boardUi.stopDiceAnimation(color, result.roll);
      this.matchState = result.state;
      this.legalMoves = result.legalMoves;
      this.refreshBoardUi();
      this.broadcastHostState();
      this.broadcastOnlineMatch();

      if (result.threeSixesForfeit || result.legalMoves.length === 0) {
        this.scheduleAiIfNeeded();
        return;
      }

      const player = this.matchState.players[color];
      if (player.isAi) {
        const pick = chooseBestAiMove(this.matchState, color, result.roll, this.lobbyConfig.difficulty);
        if (pick) {
          this.aiTimer = setTimeout(() => this.performAnimatedMove(color, pick), 420);
        }
        return;
      }

      if (hasSingleDistinctMove(this.legalMoves)) {
        this.aiTimer = setTimeout(() => this.performAnimatedMove(color, this.legalMoves[0]), 400);
      }
    }, 560);
  }

  handleTokenClick(color, tokenIdx) {
    if (!this.matchState || this.isAnimatingMove) return;
    if (this.matchState.phase !== 'SELECT') return;
    const current = getCurrentColor(this.matchState);
    if (color !== current || this.matchState.players[current].isAi) return;

    const move = this.legalMoves.find((m) => m.tokenIdx === tokenIdx);
    if (!move) return;

    if (this.matchState.mode === 'online') {
      if (color !== this.onlineState.myColor) return;
      if (!this.onlineState.isHost) {
        this.onlineRelay?.send({
          type: 'ONLINE_MOVE',
          turnId: this.matchState.turnId,
          color,
          tokenIdx,
        });
        return;
      }
    }

    clearTimeout(this.aiTimer);
    this.performAnimatedMove(color, move);
  }

  async performAnimatedMove(color, move) {
    if (!this.matchState || this.isAnimatingMove) return;
    this.isAnimatingMove = true;
    this.matchState = { ...this.matchState, phase: 'MOVING' };
    this.legalMoves = [];
    this.refreshBoardUi();
    this.broadcastHostState();
    this.broadcastOnlineMatch();

    if (move.kind === 'unlock') {
      this.boardUi.clearStepTrail();
      sound.playUnlock();
      this.refreshBoardUi({ color, tokenIdx: move.tokenIdx, progress: 0 });
      this.boardUi.pulseTokenHop(color, move.tokenIdx);
      const pt = getTokenCoords(color, move.tokenIdx, 0);
      this.boardUi.showBurst(pt[0], pt[1], 'OUT!', false);
      await waitMs(260);
    } else {
      const steps = move.toProgress - move.fromProgress;
      const trailPts = [];
      for (let s = 1; s <= steps; s += 1) {
        const fromProg = move.fromProgress + s - 1;
        const prog = move.fromProgress + s;
        trailPts.push(getTokenCoords(color, move.tokenIdx, fromProg));
        if (trailPts.length > 4) trailPts.shift();
        this.boardUi.showStepTrail(trailPts, color);
        sound.playHop(s - 1);
        this.refreshBoardUi({ color, tokenIdx: move.tokenIdx, progress: prog });
        this.boardUi.pulseTokenHop(color, move.tokenIdx);
        await waitMs(155);
      }
      this.boardUi.clearStepTrail();
    }

    const committed = commitTokenMove(this.matchState, move.tokenIdx);

    if (committed.lastEvent?.captures?.length > 0) {
      sound.playCapture();
      triggerHaptic(40);
      const cap = committed.lastEvent.captures[0];
      const cutCoords = getTokenCoords(color, move.tokenIdx, move.toProgress);
      const capStartProg = Math.max(0, Math.min(50, this.matchState.tokens[cap.color]?.[cap.tokenIdx] ?? 0));

      // Keep attacker visually planted on the cut cell while opponent rewinds back along its route
      const updatedToks = { ...this.matchState.tokens };
      updatedToks[color] = [...(updatedToks[color] || [])];
      updatedToks[color][move.tokenIdx] = move.toProgress;
      this.matchState = { ...this.matchState, tokens: updatedToks };

      this.boardUi.showBurst(cutCoords[0], cutCoords[1], 'CUT! 💥', true);

      const stepDelayMs = Math.max(14, Math.min(38, Math.round(560 / (capStartProg + 2))));
      const reverseTrail = [];
      this.boardUi.setTokenRewinding(cap.color, cap.tokenIdx, true);
      for (let p = capStartProg; p >= 0; p -= 1) {
        const pt = getTokenCoords(cap.color, cap.tokenIdx, p);
        reverseTrail.push(pt);
        if (reverseTrail.length > 5) reverseTrail.shift();
        this.boardUi.showStepTrail(reverseTrail, cap.color);
        this.refreshBoardUi({ color: cap.color, tokenIdx: cap.tokenIdx, progress: p });
        if (p % 5 === 0) sound.playHop(0);
        await waitMs(stepDelayMs);
      }
      this.boardUi.clearStepTrail();

      const startTrackPt = getTokenCoords(cap.color, cap.tokenIdx, 0);
      const yardCoords = getTokenCoords(cap.color, cap.tokenIdx, -1);
      for (let f = 1; f <= 4; f += 1) {
        const t = f / 4;
        const arc = Math.sin(t * Math.PI);
        this.refreshBoardUi({
          color: cap.color,
          tokenIdx: cap.tokenIdx,
          coords: [
            startTrackPt[0] + (yardCoords[0] - startTrackPt[0]) * t,
            startTrackPt[1] + (yardCoords[1] - startTrackPt[1]) * t - 0.65 * arc,
          ],
        });
        await waitMs(30);
      }
      this.boardUi.setTokenRewinding(cap.color, cap.tokenIdx, false);
    } else if (committed.lastEvent?.reachedHome || committed.lastEvent?.type === 'HOME') {
      sound.playHome();
      triggerHaptic(30);
      const homePt = getTokenCoords(color, move.tokenIdx, 56);
      this.boardUi.showBurst(homePt[0], homePt[1], 'HOME! 👑', false);
    }

    this.matchState = committed;
    this.isAnimatingMove = false;
    this.refreshBoardUi();
    this.broadcastHostState();
    this.broadcastOnlineMatch();

    if (this.matchState.phase === 'FINISHED') {
      sound.playVictory();
      this.showWinnerModal();
      return;
    }

    this.scheduleAiIfNeeded();
  }

  scheduleAiIfNeeded() {
    clearTimeout(this.aiTimer);
    if (!this.matchState || this.matchState.phase !== 'ROLL') return;
    const current = getCurrentColor(this.matchState);
    if (!this.matchState.players[current].isAi) return;

    const hasRemote = this.remotePeerSeenAt && (Date.now() - this.remotePeerSeenAt < 45000);
    const delay = hasRemote ? 1300 : 750;
    this.aiTimer = setTimeout(() => {
      if (this.matchState && this.matchState.phase === 'ROLL' && getCurrentColor(this.matchState) === current) {
        this.executeDiceRoll(current);
      }
    }, delay);
  }

  showWinnerModal() {
    const confettiEl = document.getElementById('winnerConfetti');
    if (confettiEl) {
      const palette = ['#facc15', '#e11d2e', '#00a651', '#0088ee', '#ec4899', '#38bdf8'];
      confettiEl.innerHTML = Array.from({ length: 34 }, (_, i) => {
        const left = ((i * 29 + 7) % 98);
        const delay = ((i * 0.13) % 1.4).toFixed(2);
        const dur = (1.8 + (i % 5) * 0.25).toFixed(2);
        const bg = palette[i % palette.length];
        return `<span class="confetti-bit" style="left:${left}%;background:${bg};animation-delay:${delay}s;animation-duration:${dur}s"></span>`;
      }).join('');
    }
    const listEl = document.getElementById('winnerPodiumList');
    const medals = ['🥇 1st', '🥈 2nd', '🥉 3rd', '4th'];
    listEl.innerHTML = this.matchState.winners.map((c, idx) => {
      const p = this.matchState.players[c];
      return `
        <div class="podium-row">
          <span class="podium-rank">${medals[idx] || `#${idx + 1}`}</span>
          <span class="podium-dot" style="background:${COLOR_META[c].hex}"></span>
          <span class="podium-name">${this.escapeAttr(p.name)}</span>
        </div>
      `;
    }).join('');
    this.modalWinner.classList.remove('hidden');
  }

  // ================= REMOTE CONTROLLER (PHONE 2) =================

  connectRemote(code) {
    this.disconnectRemote(false);
    this.remoteConnected = false;

    this.remoteRelay = createRelayClient({
      role: 'remote',
      code,
      topicPrefix: 'ludoking-antigem-v1',
      onStatusChange: (status) => {
        if (status.online && !this.remoteConnected) {
          this.remoteRelay?.send({ type: 'HELLO' });
        }
      },
      onMessage: (msg) => {
        if (msg.type === 'SYNC_STATE') {
          clearTimeout(this.remoteConnectTimeout);
          if (!this.remoteConnected) {
            this.remoteConnected = true;
            try {
              localStorage.setItem(STORAGE_LAST_REMOTE_CODE, code);
              this.remoteUi.setRecentCode(code);
            } catch {}
            this.remoteUi.setConnected(msg);
          } else {
            this.remoteUi.updateHostState(msg);
          }
        }
      },
    });

    this.remoteRelay.send({ type: 'HELLO' });
    this.remoteHelloTimer = setInterval(() => {
      if (!this.remoteConnected && this.remoteRelay) {
        this.remoteRelay.send({ type: 'HELLO' });
      }
    }, 1100);

    this.remoteConnectTimeout = setTimeout(() => {
      if (!this.remoteConnected) {
        this.disconnectRemote(false);
        this.remoteUi.setConnectionError(
          'Host nahi mila! Check karein ki Ludo phone par yahi 6-digit code active hai aur internet on hai.'
        );
      }
    }, 10000);
  }

  disconnectRemote(resetUi = true) {
    clearInterval(this.remoteHelloTimer);
    clearTimeout(this.remoteConnectTimeout);
    this.remoteConnected = false;
    if (this.remoteRelay) {
      this.remoteRelay.close();
      this.remoteRelay = null;
    }
    if (resetUi) {
      this.remoteUi.setDisconnected();
    }
  }

  sendRemoteDiceCmd({ turnId, color, value }) {
    if (!this.remoteRelay || !this.remoteConnected) return;
    this.remoteRelay.send({
      type: 'SET_DICE',
      turnId,
      color,
      value,
    });
  }
}

function waitMs(ms) {
  return new Promise((resolve) => setTimeout(resolve, ms));
}

window.addEventListener('DOMContentLoaded', () => {
  const app = new LudoApp();
  window.__ludoApp = app;
});

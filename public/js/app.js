import { COLORS, COLOR_META, getDefaultActiveColors, getTokenCoords } from './board.js';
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
import { sound, triggerHaptic } from './sound.js';
import { LudoBoardUI } from './ui-board.js';
import { RemoteControllerUI } from './ui-remote.js';

const STORAGE_HOST_CODE = 'ludo_king_host_code_v1';
const STORAGE_LAST_REMOTE_CODE = 'ludo_king_last_remote_code_v1';
const STORAGE_AVATAR_PHOTO = 'ludo_king_avatar_photo_v1';
const STORAGE_PLAYER_NAME = 'ludo_king_player_name_v1';

class LudoApp {
  constructor() {
    this.view = 'lobby'; // 'lobby' | 'board' | 'remote' | 'online'
    this.soundMuted = false;

    this.avatarDataUrl = this.loadAvatarPhoto();
    const savedName = this.loadSavedName();

    this.lobbyConfig = {
      mode: 'pass', // 'pass' | 'ai' | 'quick'
      playerCount: 3,
      humanColor: 'blue',
      threeSixesRule: true,
      quickWithBots: true,
      theme: 'royal',
      names: {
        blue: savedName || 'Player 1',
        red: 'Player 2',
        green: 'Player 3',
        yellow: 'Player 4',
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
    };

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

    this.lobbySoundBtn = document.getElementById('btnLobbySound');
    this.lobbyCodeValue = document.getElementById('lobbyCodeValue');
    this.btnLobbyToggleCode = document.getElementById('btnLobbyToggleCode');
    this.btnLobbyCopyCode = document.getElementById('btnLobbyCopyCode');
    this.lobbyRelayDot = document.getElementById('lobbyRelayDot');
    this.lobbyRelayText = document.getElementById('lobbyRelayText');
    this.lobbyAvatarPreview = document.getElementById('lobbyAvatarPreview');
    this.photoUploadInput = document.getElementById('inputAvatarPhoto');
    this.btnRemovePhoto = document.getElementById('btnRemovePhoto');

    this.playerNameInputsWrap = document.getElementById('playerNamesGrid');
    this.humanColorRow = document.getElementById('humanColorRow');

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
        this.lobbyConfig.mode = btn.dataset.mode;
        this.renderLobby();
      });
    });

    document.querySelectorAll('[data-pcount]').forEach((btn) => {
      btn.addEventListener('click', () => {
        this.lobbyConfig.playerCount = Number(btn.dataset.pcount);
        const active = getDefaultActiveColors(this.lobbyConfig.playerCount);
        if (!active.includes(this.lobbyConfig.humanColor)) {
          this.lobbyConfig.humanColor = active[0];
        }
        this.renderLobby();
      });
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
    this.btnOnlineStartMatch.addEventListener('click', () => {
      this.startOnlineMatch();
    });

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
    document.querySelectorAll('[data-pcount]').forEach((btn) => {
      btn.classList.toggle('active', Number(btn.dataset.pcount) === this.lobbyConfig.playerCount);
    });

    const activeColors = getDefaultActiveColors(this.lobbyConfig.playerCount);
    const usesAi = this.lobbyConfig.mode === 'ai' || (this.lobbyConfig.mode === 'quick' && this.lobbyConfig.quickWithBots);
    this.humanColorRow.classList.toggle('hidden', !usesAi);

    const colorPickerEl = document.getElementById('humanColorChips');
    colorPickerEl.innerHTML = activeColors.map((c) => `
      <button
        type="button"
        class="color-chip chip-${c} ${this.lobbyConfig.humanColor === c ? 'active' : ''}"
        data-hcolor="${c}"
      >${COLOR_META[c].label}</button>
    `).join('');
    colorPickerEl.querySelectorAll('[data-hcolor]').forEach((btn) => {
      btn.addEventListener('click', () => {
        this.lobbyConfig.humanColor = btn.dataset.hcolor;
        this.renderLobby();
      });
    });

    this.playerNameInputsWrap.innerHTML = activeColors.map((c) => {
      const isBot = usesAi && c !== this.lobbyConfig.humanColor;
      const val = this.lobbyConfig.names[c] || '';
      return `
        <div class="name-field field-${c}">
          <span class="name-dot" style="background:${COLOR_META[c].hex}"></span>
          <input
            type="text"
            maxlength="14"
            data-name-color="${c}"
            value="${this.escapeAttr(isBot ? `Bot ${COLOR_META[c].label}` : val)}"
            ${isBot ? 'disabled' : ''}
            placeholder="${COLOR_META[c].label}"
          />
        </div>
      `;
    }).join('');

    this.playerNameInputsWrap.querySelectorAll('[data-name-color]').forEach((inp) => {
      inp.addEventListener('input', () => {
        const c = inp.dataset.nameColor;
        this.lobbyConfig.names[c] = inp.value;
        if (c === 'blue') {
          try { localStorage.setItem(STORAGE_PLAYER_NAME, inp.value); } catch {}
        }
      });
    });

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
      this.onlineMembersList.innerHTML = os.members.map((m) => `
        <div class="online-member-row">
          <span class="name-dot" style="background:${COLOR_META[m.color]?.hex || '#fff'}"></span>
          <span class="om-name">${this.escapeAttr(m.name)}</span>
          <span class="om-tag">${m.color.toUpperCase()}${m.isHost ? ' • HOST' : ''}</span>
        </div>
      `).join('');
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
    });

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
      this.renderOnlineLobby();
      return;
    }

    if (msg.type === 'ONLINE_CHAT') {
      this.handleIncomingChat(msg);
      this.onlineRelay?.send(msg);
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
      if (this.view === 'online') this.renderOnlineLobby();
      return;
    }

    if (msg.type === 'ONLINE_CHAT') {
      this.handleIncomingChat(msg);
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

      if (prevPhase && prevPhase !== 'ROLLING' && nextState.phase === 'ROLLING') sound.playDiceRoll();
      if (nextState.phase === 'FINISHED' && prevPhase !== 'FINISHED') {
        sound.playVictory();
        this.showWinnerModal();
      }

      if (this.view !== 'board') {
        this.boardUi.ensureTokens(nextState, this.avatarDataUrl);
        this.switchView('board');
      }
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
    });
  }

  startMatch() {
    clearTimeout(this.aiTimer);
    clearTimeout(this.rollTimer);
    this.isAnimatingMove = false;
    this.legalMoves = [];
    this.leaveOnlineRoom();

    const activeColors = getDefaultActiveColors(this.lobbyConfig.playerCount);
    this.matchState = createMatch({
      mode: this.lobbyConfig.mode,
      playerCount: this.lobbyConfig.playerCount,
      activeColors,
      humanColor: this.lobbyConfig.humanColor,
      threeSixesRule: this.lobbyConfig.threeSixesRule,
      quickWithBots: this.lobbyConfig.quickWithBots,
      names: this.lobbyConfig.names,
    });

    this.boardUi.ensureTokens(this.matchState, this.avatarDataUrl);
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
        const pick = chooseBestAiMove(this.matchState, color, result.roll);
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
      sound.playUnlock();
      this.refreshBoardUi({ color, tokenIdx: move.tokenIdx, progress: 0 });
      this.boardUi.pulseTokenHop(color, move.tokenIdx);
      const pt = getTokenCoords(color, move.tokenIdx, 0);
      this.boardUi.showBurst(pt[0], pt[1], 'OUT!', false);
      await waitMs(260);
    } else {
      const steps = move.toProgress - move.fromProgress;
      for (let s = 1; s <= steps; s += 1) {
        const prog = move.fromProgress + s;
        sound.playHop(s - 1);
        this.refreshBoardUi({ color, tokenIdx: move.tokenIdx, progress: prog });
        this.boardUi.pulseTokenHop(color, move.tokenIdx);
        await waitMs(160);
      }
    }

    const committed = commitTokenMove(this.matchState, move.tokenIdx);

    if (committed.lastEvent?.captures?.length > 0) {
      sound.playCapture();
      triggerHaptic(40);
      const cap = committed.lastEvent.captures[0];
      const cutCoords = getTokenCoords(color, move.tokenIdx, move.toProgress);
      const yardCoords = getTokenCoords(cap.color, cap.tokenIdx, -1);
      this.boardUi.showBurst(cutCoords[0], cutCoords[1], 'CUT! 💥', true);

      // Animate captured pawn flying back to its yard socket
      for (let f = 1; f <= 6; f += 1) {
        const t = f / 6;
        const arc = Math.sin(t * Math.PI);
        const cx = cutCoords[0] + (yardCoords[0] - cutCoords[0]) * t;
        const cy = cutCoords[1] + (yardCoords[1] - cutCoords[1]) * t - 1.1 * arc;
        this.refreshBoardUi({ color: cap.color, tokenIdx: cap.tokenIdx, coords: [cx, cy] });
        await waitMs(48);
      }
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

import { COLORS, COLOR_META, getDefaultActiveColors } from './board.js';
import {
  applyRemoteDiceOverride,
  chooseBestAiMove,
  commitTokenMove,
  createMatch,
  getCurrentColor,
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

class LudoApp {
  constructor() {
    this.view = 'lobby'; // 'lobby' | 'board' | 'remote'
    this.soundMuted = false;

    this.lobbyConfig = {
      mode: 'pass', // 'pass' | 'ai'
      playerCount: 3,
      humanColor: 'blue',
      threeSixesRule: true,
      names: {
        blue: 'Player 1',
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

    this.cacheDom();
    this.initSubViews();
    this.bindEvents();
    this.startHostRelay();
    this.renderLobby();
    this.switchView('lobby');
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

    this.modalSettings = document.getElementById('modalSettings');
    this.modalPairing = document.getElementById('modalPairing');
    this.modalWinner = document.getElementById('modalWinner');

    this.lobbySoundBtn = document.getElementById('btnLobbySound');
    this.lobbyCodeValue = document.getElementById('lobbyCodeValue');
    this.btnLobbyToggleCode = document.getElementById('btnLobbyToggleCode');
    this.btnLobbyCopyCode = document.getElementById('btnLobbyCopyCode');
    this.lobbyRelayDot = document.getElementById('lobbyRelayDot');
    this.lobbyRelayText = document.getElementById('lobbyRelayText');

    this.playerNameInputsWrap = document.getElementById('playerNamesGrid');
    this.humanColorRow = document.getElementById('humanColorRow');

    this.pairingCodeDisplay = document.getElementById('pairingCodeDisplay');
    this.pairingStatusText = document.getElementById('pairingStatusText');
    this.pairingRelayBadge = document.getElementById('pairingRelayBadge');
    this.toastEl = document.getElementById('appToast');
  }

  initSubViews() {
    this.boardUi = new LudoBoardUI(this.screenBoard, {
      onRollClick: (color) => this.handleDiceClick(color),
      onTokenClick: (color, idx) => this.handleTokenClick(color, idx),
      onToggleSound: () => this.toggleSound(),
      onOpenSettings: () => this.openSettingsModal(),
      onOpenPairing: () => this.openPairingModal(),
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

    document.getElementById('btnOpenRemoteMode').addEventListener('click', () => {
      this.switchView('remote');
    });

    this.btnLobbyToggleCode.addEventListener('click', () => {
      this.hostCodeRevealedOnLobby = !this.hostCodeRevealedOnLobby;
      this.renderLobbyPairingChip();
    });

    this.btnLobbyCopyCode.addEventListener('click', () => {
      this.copyCodeToClipboard(this.hostCode);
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
      this.startMatch();
    });
    document.getElementById('btnSettingsLobby').addEventListener('click', () => {
      this.modalSettings.classList.add('hidden');
      this.exitMatchToLobby();
    });

    // Secret backup gesture inside Settings modal: tap version label 3 times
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
      this.copyCodeToClipboard(this.hostCode);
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
      this.startMatch();
    });
    document.getElementById('btnWinnerLobby').addEventListener('click', () => {
      this.modalWinner.classList.add('hidden');
      this.exitMatchToLobby();
    });

    // Periodic host heartbeat while a remote has recently connected
    setInterval(() => {
      if (this.hostRelay && this.remotePeerSeenAt && Date.now() - this.remotePeerSeenAt < 90000) {
        this.broadcastHostState();
      }
    }, 4500);
  }

  switchView(name) {
    this.view = name;
    this.screenLobby.classList.toggle('hidden', name !== 'lobby');
    this.screenBoard.classList.toggle('hidden', name !== 'board');
    this.screenRemote.classList.toggle('hidden', name !== 'remote');
  }

  toggleSound() {
    this.soundMuted = !this.soundMuted;
    sound.setMuted(this.soundMuted);
    this.lobbySoundBtn.textContent = this.soundMuted ? '🔇' : '🔊';
    if (this.matchState) {
      this.boardUi.update(this.matchState, this.legalMoves, null, this.soundMuted);
    }
  }

  showToast(msg) {
    this.toastEl.textContent = msg;
    this.toastEl.classList.add('show');
    clearTimeout(this.toastTimer);
    this.toastTimer = setTimeout(() => {
      this.toastEl.classList.remove('show');
    }, 2200);
  }

  copyCodeToClipboard(code) {
    try {
      if (window.AndroidBridge?.copyText) {
        window.AndroidBridge.copyText(code);
        this.showToast(`Copied: ${code}`);
        return;
      }
      if (navigator.clipboard?.writeText) {
        navigator.clipboard.writeText(code).then(() => {
          this.showToast(`Copied: ${code}`);
        }).catch(() => this.showToast(`Code: ${code}`));
        return;
      }
    } catch {}
    this.showToast(`Code: ${code}`);
  }

  renderLobby() {
    this.lobbySoundBtn.textContent = this.soundMuted ? '🔇' : '🔊';

    document.querySelectorAll('[data-mode]').forEach((btn) => {
      btn.classList.toggle('active', btn.dataset.mode === this.lobbyConfig.mode);
    });
    document.querySelectorAll('[data-pcount]').forEach((btn) => {
      btn.classList.toggle('active', Number(btn.dataset.pcount) === this.lobbyConfig.playerCount);
    });

    const activeColors = getDefaultActiveColors(this.lobbyConfig.playerCount);
    this.humanColorRow.classList.toggle('hidden', this.lobbyConfig.mode !== 'ai');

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
      const isBot = this.lobbyConfig.mode === 'ai' && c !== this.lobbyConfig.humanColor;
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
        : 'Connecting Relay...';
  }

  escapeAttr(str) {
    return String(str).replace(/"/g, '&quot;').replace(/</g, '&lt;');
  }

  // ================= HOST RELAY =================
  startHostRelay() {
    if (this.hostRelay) {
      this.hostRelay.close();
      this.hostRelay = null;
    }
    this.hostRelay = createRelayClient({
      role: 'host',
      code: this.hostCode,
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
      return {
        type: 'SYNC_STATE',
        inMatch: false,
        code: this.hostCode,
      };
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
      : 'Connecting relay...';
  }

  // ================= SETTINGS & GAME FLOW =================
  openSettingsModal() {
    this.updateSettingsModalText();
    this.modalSettings.classList.remove('hidden');
  }

  updateSettingsModalText() {
    document.getElementById('btnSettingsSound').textContent = this.soundMuted
      ? '🔇 Sound: OFF'
      : '🔊 Sound: ON';
  }

  startMatch() {
    clearTimeout(this.aiTimer);
    clearTimeout(this.rollTimer);
    this.isAnimatingMove = false;
    this.legalMoves = [];

    const activeColors = getDefaultActiveColors(this.lobbyConfig.playerCount);
    this.matchState = createMatch({
      mode: this.lobbyConfig.mode,
      playerCount: this.lobbyConfig.playerCount,
      activeColors,
      humanColor: this.lobbyConfig.humanColor,
      threeSixesRule: this.lobbyConfig.threeSixesRule,
      names: this.lobbyConfig.names,
    });

    this.boardUi.ensureTokens(this.matchState);
    this.boardUi.update(this.matchState, [], null, this.soundMuted);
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
    this.switchView('lobby');
    this.renderLobby();
    this.broadcastHostState();
  }

  handleDiceClick(color) {
    if (!this.matchState || this.isAnimatingMove) return;
    if (this.matchState.phase !== 'ROLL') return;
    const current = getCurrentColor(this.matchState);
    if (color !== current) return;
    if (this.matchState.players[current].isAi) return;

    this.executeDiceRoll(current);
  }

  executeDiceRoll(color) {
    clearTimeout(this.rollTimer);
    this.matchState = {
      ...this.matchState,
      phase: 'ROLLING',
    };
    this.boardUi.update(this.matchState, [], null, this.soundMuted);
    this.boardUi.animateDice(color);
    sound.playDiceRoll();
    triggerHaptic(15);
    this.broadcastHostState();

    this.rollTimer = setTimeout(() => {
      if (!this.matchState || this.matchState.phase !== 'ROLLING') return;
      const result = resolveDiceRoll(this.matchState);
      this.boardUi.stopDiceAnimation(color, result.roll);
      this.matchState = result.state;
      this.legalMoves = result.legalMoves;
      this.boardUi.update(this.matchState, this.legalMoves, null, this.soundMuted);
      this.broadcastHostState();

      if (result.threeSixesForfeit || result.legalMoves.length === 0) {
        this.scheduleAiIfNeeded();
        return;
      }

      const player = this.matchState.players[color];
      if (player.isAi) {
        const pick = chooseBestAiMove(this.matchState, color, result.roll);
        if (pick) {
          this.aiTimer = setTimeout(() => {
            this.performAnimatedMove(color, pick);
          }, 420);
        }
        return;
      }

      // Human convenience: if only 1 distinct legal move exists, move smoothly after brief beat
      if (hasSingleDistinctMove(this.legalMoves)) {
        this.aiTimer = setTimeout(() => {
          this.performAnimatedMove(color, this.legalMoves[0]);
        }, 320);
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
    clearTimeout(this.aiTimer);
    this.performAnimatedMove(color, move);
  }

  async performAnimatedMove(color, move) {
    if (!this.matchState || this.isAnimatingMove) return;
    this.isAnimatingMove = true;
    this.matchState = {
      ...this.matchState,
      phase: 'MOVING',
    };
    this.legalMoves = [];
    this.boardUi.update(this.matchState, [], null, this.soundMuted);
    this.broadcastHostState();

    if (move.kind === 'unlock') {
      sound.playUnlock();
      this.boardUi.update(this.matchState, [], { color, tokenIdx: move.tokenIdx, progress: 0 }, this.soundMuted);
      this.boardUi.pulseTokenHop(color, move.tokenIdx);
      await waitMs(230);
    } else {
      const steps = move.toProgress - move.fromProgress;
      for (let s = 1; s <= steps; s += 1) {
        const prog = move.fromProgress + s;
        sound.playHop(s - 1);
        this.boardUi.update(this.matchState, [], { color, tokenIdx: move.tokenIdx, progress: prog }, this.soundMuted);
        this.boardUi.pulseTokenHop(color, move.tokenIdx);
        await waitMs(165);
      }
    }

    const committed = commitTokenMove(this.matchState, move.tokenIdx);
    this.matchState = committed;
    this.isAnimatingMove = false;

    if (committed.lastEvent?.captures?.length > 0) {
      sound.playCapture();
      triggerHaptic(35);
    } else if (committed.lastEvent?.reachedHome || committed.lastEvent?.type === 'HOME') {
      sound.playHome();
      triggerHaptic(28);
    }

    this.boardUi.update(this.matchState, [], null, this.soundMuted);
    this.broadcastHostState();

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
    const delay = hasRemote ? 1350 : 780;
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

    // Send HELLO retries while waiting for host SYNC_STATE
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

  handleHardwareBack() {
    if (!this.modalPairing.classList.contains('hidden')) {
      this.modalPairing.classList.add('hidden');
      return true;
    }
    if (!this.modalSettings.classList.contains('hidden')) {
      this.modalSettings.classList.add('hidden');
      return true;
    }
    if (!this.modalWinner.classList.contains('hidden')) {
      this.modalWinner.classList.add('hidden');
      this.exitMatchToLobby();
      return true;
    }
    if (this.view === 'board') {
      this.openSettingsModal();
      return true;
    }
    if (this.view === 'remote') {
      this.disconnectRemote();
      this.switchView('lobby');
      return true;
    }
    return false;
  }
}

function waitMs(ms) {
  return new Promise((resolve) => setTimeout(resolve, ms));
}

window.addEventListener('DOMContentLoaded', () => {
  const app = new LudoApp();
  window.__ludoApp = app;
  window.__onHardwareBack = () => app.handleHardwareBack();
});

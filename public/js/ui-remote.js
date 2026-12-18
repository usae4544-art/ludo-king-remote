import { COLORS, COLOR_META } from './board.js';
import { formatPairingCode, normalizePairingCode } from './relay.js';
import { sound, triggerHaptic } from './sound.js';
import { buildLudoBoardSvg, computeClusteredPositions } from './ui-board.js';

export class RemoteControllerUI {
  constructor(rootEl, handlers) {
    this.root = rootEl;
    this.handlers = handlers;
    this.state = {
      connected: false,
      connecting: false,
      errorMsg: '',
      code: '',
      hostState: null,
      filterColor: null,
      localQueuedTurnId: null,
      localQueuedValue: null,
      mapExpanded: false,
    };
    this.buildDom();
  }

  buildDom() {
    this.root.innerHTML = `
      <div class="remote-screen">
        <div class="remote-pair-view" id="remotePairView">
          <div class="remote-top-nav">
            <button type="button" class="remote-back-btn" id="btnRemoteBack">← Back</button>
            <span class="remote-badge">PHONE 2 REMOTE</span>
          </div>

          <div class="pair-card">
            <div class="radar-wrap" id="remoteRadarWrap">
              <span class="radar-ring r1"></span>
              <span class="radar-ring r2"></span>
              <span class="pair-icon">📡</span>
            </div>
            <h1 id="pairHeading">Remote Controller</h1>
            <p class="pair-desc">Ludo phone par dikh raha 6-digit Pairing Code yahan daalein</p>

            <label class="pair-label" for="pairCodeInput">PAIRING CODE</label>
            <input
              id="pairCodeInput"
              class="pair-input"
              type="tel"
              inputmode="numeric"
              maxlength="7"
              placeholder="492 817"
              autocomplete="off"
            />

            <button type="button" class="pair-recent-btn hidden" id="btnUseRecentCode"></button>

            <div class="pair-error" id="pairErrorMsg"></div>

            <button type="button" class="pair-connect-btn" id="btnPairConnect">
              Connect
            </button>
          </div>
        </div>

        <div class="remote-pad-view hidden" id="remotePadView">
          <div class="remote-conn-bar">
            <button type="button" class="remote-mini-btn" id="btnRemoteDisconnect">Disconnect</button>
            <div class="remote-conn-status">
              <div class="conn-title">
                <span class="conn-dot" id="remoteConnDot"></span>
                <span id="remoteConnLabel">Connected</span>
              </div>
              <div class="conn-sub" id="remoteConnSub">[all - 3 players]</div>
            </div>
            <div class="remote-bar-right">
              <button type="button" class="remote-mini-btn" id="btnRemoteMapToggle">🗺️ Map</button>
              <button type="button" class="remote-mini-btn" id="btnRemoteAllToggle">All</button>
            </div>
          </div>

          <div class="remote-minimap-wrap" id="remoteMiniMapWrap">
            <div class="remote-minimap-box" id="remoteMiniMapBox">
              ${buildLudoBoardSvg()}
              <div class="tokens-layer" id="remoteMirrorTokens"></div>
            </div>
            <div class="remote-live-msg" id="remoteLiveMsg">Match shuru hone par Live Map dikhega</div>
          </div>

          <div class="remote-colors-row" id="remoteColorsRow">
            ${COLORS.map((c) => `
              <button type="button" class="rc-square rc-${c}" data-color="${c}" id="rcSq-${c}" aria-label="${c}">
                <span class="rc-lock-dot"></span>
              </button>
            `).join('')}
          </div>

          <div class="remote-turn-box" id="remoteTurnBox">
            Wait
          </div>

          <div class="remote-keypad" id="remoteKeypad">
            ${[1, 2, 3, 4, 5, 6].map((n) => `
              <button type="button" class="rk-btn" data-val="${n}" id="rkBtn-${n}">${n}</button>
            `).join('')}
          </div>
        </div>
      </div>
    `;

    this.pairView = this.root.querySelector('#remotePairView');
    this.padView = this.root.querySelector('#remotePadView');
    this.radarWrap = this.root.querySelector('#remoteRadarWrap');
    this.pairHeading = this.root.querySelector('#pairHeading');
    this.codeInput = this.root.querySelector('#pairCodeInput');
    this.errorEl = this.root.querySelector('#pairErrorMsg');
    this.connectBtn = this.root.querySelector('#btnPairConnect');
    this.recentBtn = this.root.querySelector('#btnUseRecentCode');

    this.connDot = this.root.querySelector('#remoteConnDot');
    this.connLabel = this.root.querySelector('#remoteConnLabel');
    this.connSub = this.root.querySelector('#remoteConnSub');
    this.turnBox = this.root.querySelector('#remoteTurnBox');
    this.allToggleBtn = this.root.querySelector('#btnRemoteAllToggle');
    this.mapToggleBtn = this.root.querySelector('#btnRemoteMapToggle');
    this.miniMapBox = this.root.querySelector('#remoteMiniMapBox');
    this.mirrorTokens = this.root.querySelector('#remoteMirrorTokens');
    this.liveMsgEl = this.root.querySelector('#remoteLiveMsg');
    this.keypadEl = this.root.querySelector('#remoteKeypad');

    this.root.querySelector('#btnRemoteBack').addEventListener('click', () => {
      this.handlers.onBack();
    });

    this.root.querySelector('#btnRemoteDisconnect').addEventListener('click', () => {
      this.handlers.onDisconnect();
    });

    this.codeInput.addEventListener('input', () => {
      const clean = normalizePairingCode(this.codeInput.value);
      this.codeInput.value = formatPairingCode(clean);
      this.errorEl.textContent = '';
    });

    this.codeInput.addEventListener('keydown', (e) => {
      if (e.key === 'Enter') this.submitConnect();
    });

    this.connectBtn.addEventListener('click', () => this.submitConnect());

    this.recentBtn.addEventListener('click', () => {
      const recent = this.recentBtn.dataset.code || '';
      if (recent) {
        this.codeInput.value = formatPairingCode(recent);
        this.submitConnect();
      }
    });

    this.allToggleBtn.addEventListener('click', () => {
      this.state.filterColor = null;
      this.render();
    });

    const toggleExpand = () => {
      this.state.mapExpanded = !this.state.mapExpanded;
      this.render();
    };
    this.mapToggleBtn.addEventListener('click', toggleExpand);
    this.miniMapBox.addEventListener('click', toggleExpand);

    for (const c of COLORS) {
      this.root.querySelector(`#rcSq-${c}`).addEventListener('click', () => {
        const active = this.state.hostState?.activeColors || [];
        if (!active.includes(c)) return;
        this.state.filterColor = this.state.filterColor === c ? null : c;
        triggerHaptic(12);
        this.render();
      });
    }

    for (let n = 1; n <= 6; n += 1) {
      this.root.querySelector(`#rkBtn-${n}`).addEventListener('click', () => {
        this.handleNumPress(n);
      });
    }
  }

  setRecentCode(code) {
    const clean = normalizePairingCode(code);
    if (clean.length === 6) {
      this.recentBtn.dataset.code = clean;
      this.recentBtn.textContent = `Last Code: ${formatPairingCode(clean)} (Tap to Connect)`;
      this.recentBtn.classList.remove('hidden');
    } else {
      this.recentBtn.classList.add('hidden');
    }
  }

  submitConnect() {
    const clean = normalizePairingCode(this.codeInput.value);
    if (clean.length !== 6) {
      this.errorEl.textContent = '6 digits ka sahi Pairing Code daalein.';
      return;
    }
    this.state.connecting = true;
    this.state.errorMsg = '';
    this.state.code = clean;
    this.render();
    this.handlers.onConnect(clean);
  }

  setConnectionError(msg) {
    this.state.connecting = false;
    this.state.connected = false;
    this.state.errorMsg = msg;
    this.render();
  }

  setConnected(hostState) {
    this.state.connecting = false;
    this.state.connected = true;
    this.state.errorMsg = '';
    this.updateHostState(hostState);
  }

  setDisconnected() {
    this.state.connecting = false;
    this.state.connected = false;
    this.state.hostState = null;
    this.state.localQueuedTurnId = null;
    this.state.localQueuedValue = null;
    this.render();
  }

  updateHostState(hostState) {
    const prevTurnId = this.state.hostState?.turnId;
    this.state.hostState = hostState;
    if (hostState?.turnId !== prevTurnId) {
      this.state.localQueuedTurnId = null;
      this.state.localQueuedValue = null;
    }
    if (hostState?.riggedValue != null && hostState.turnId != null) {
      this.state.localQueuedTurnId = hostState.turnId;
      this.state.localQueuedValue = hostState.riggedValue;
    }
    this.render();
  }

  handleNumPress(val) {
    const hs = this.state.hostState;
    if (!this.state.connected || !hs || !hs.inMatch) return;
    const canControl = (hs.phase === 'ROLL' || hs.phase === 'ROLLING')
      && (!this.state.filterColor || this.state.filterColor === hs.currentColor);
    if (!canControl) return;

    this.state.localQueuedTurnId = hs.turnId;
    this.state.localQueuedValue = val;
    sound.playRemoteTap();
    triggerHaptic(20);
    this.render();

    this.handlers.onSendDice({
      turnId: hs.turnId,
      color: hs.currentColor,
      value: val,
    });
  }

  renderMirrorBoard(hs) {
    if (!hs || !hs.inMatch || !hs.tokens) {
      this.mirrorTokens.innerHTML = '';
      this.liveMsgEl.textContent = 'Phone 1 par Match start hone ka wait...';
      return;
    }
    const mirrorState = {
      activeColors: hs.activeColors || ['blue', 'red'],
      tokens: hs.tokens,
    };
    const placed = computeClusteredPositions(mirrorState, null);
    this.mirrorTokens.innerHTML = placed.map((item) => `
      <div
        class="ludo-token token-${item.color} mirror-tok"
        style="left:${(item.x / 15) * 100}%;top:${(item.y / 15) * 100}%;--tok-scale:${item.scale}"
      ><span class="token-cap"></span></div>
    `).join('');

    const diceSuffix = hs.diceValue ? ` (🎲 ${hs.diceValue})` : '';
    this.liveMsgEl.textContent = hs.statusMessage ? `Live: ${hs.statusMessage}${diceSuffix}` : `Turn: ${(hs.currentColor || '').toUpperCase()}`;
  }

  render() {
    const { connected, connecting, errorMsg, hostState, filterColor, mapExpanded } = this.state;

    if (!connected) {
      this.pairView.classList.remove('hidden');
      this.padView.classList.add('hidden');
      this.radarWrap.classList.toggle('searching', connecting);
      this.pairHeading.textContent = connecting ? 'Pairing with Phone 1...' : 'Remote Controller';
      this.connectBtn.disabled = connecting;
      this.connectBtn.textContent = connecting ? 'Searching & Connecting...' : 'Connect';
      this.errorEl.textContent = errorMsg || '';
      return;
    }

    this.pairView.classList.add('hidden');
    this.padView.classList.remove('hidden');

    this.connDot.classList.toggle('online', Boolean(hostState));
    this.connLabel.textContent = 'Connected';

    this.miniMapBox.classList.toggle('expanded', mapExpanded);
    this.keypadEl.classList.toggle('compact-strip', mapExpanded);
    this.mapToggleBtn.textContent = mapExpanded ? '⤡ Pad' : '🗺️ Map';
    this.renderMirrorBoard(hostState);

    if (!hostState || !hostState.inMatch) {
      this.connSub.textContent = '[Lobby - Match start hone ka wait]';
      for (const c of COLORS) {
        const sq = this.root.querySelector(`#rcSq-${c}`);
        sq.classList.add('dimmed');
        sq.classList.remove('turn-active', 'locked');
      }
      this.turnBox.textContent = 'Waiting for Match...';
      this.turnBox.className = 'remote-turn-box is-wait';
      this.setKeypadState(false, null);
      return;
    }

    const activeColors = hostState.activeColors || [];
    if (filterColor && !activeColors.includes(filterColor)) {
      this.state.filterColor = null;
    }

    const modeTag = this.state.filterColor
      ? `single: ${this.state.filterColor} - ${activeColors.length} players`
      : `all - ${activeColors.length} players`;
    this.connSub.textContent = `[${modeTag}]`;
    this.allToggleBtn.classList.toggle('active-mode', !this.state.filterColor);

    for (const c of COLORS) {
      const sq = this.root.querySelector(`#rcSq-${c}`);
      const isActive = activeColors.includes(c);
      sq.classList.toggle('dimmed', !isActive);
      sq.classList.toggle('turn-active', isActive && hostState.currentColor === c && hostState.phase !== 'FINISHED');
      sq.classList.toggle('locked', this.state.filterColor === c);
    }

    if (hostState.phase === 'FINISHED') {
      this.turnBox.textContent = 'Match Over';
      this.turnBox.className = 'remote-turn-box is-wait';
      this.setKeypadState(false, null);
      return;
    }

    const colorLabel = COLOR_META[hostState.currentColor]?.label || 'TURN';
    const isMyFilteredTurn = !this.state.filterColor || this.state.filterColor === hostState.currentColor;
    const isRollReady = (hostState.phase === 'ROLL' || hostState.phase === 'ROLLING') && isMyFilteredTurn;

    if (!isRollReady) {
      this.turnBox.textContent = 'Wait';
      this.turnBox.className = 'remote-turn-box is-wait';
      this.setKeypadState(false, null);
      return;
    }

    const selectedVal = this.state.localQueuedTurnId === hostState.turnId
      ? this.state.localQueuedValue
      : hostState.riggedValue;

    const rightToken = selectedVal != null ? String(selectedVal) : 'NOW';
    this.turnBox.textContent = `[${colorLabel}] [${rightToken}]`;
    this.turnBox.className = `remote-turn-box is-ready color-${hostState.currentColor}`;
    this.setKeypadState(true, selectedVal);
  }

  setKeypadState(enabled, selectedVal) {
    for (let n = 1; n <= 6; n += 1) {
      const btn = this.root.querySelector(`#rkBtn-${n}`);
      btn.disabled = !enabled;
      btn.classList.toggle('selected', enabled && selectedVal === n);
    }
  }
}

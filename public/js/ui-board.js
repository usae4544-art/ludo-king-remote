import {
  COLORS,
  COLOR_META,
  HOME_STRETCH,
  OUTER_TRACK,
  STAR_OUTER_INDICES,
  getTokenCoords,
} from './board.js';

const START_ARROWS = [
  { row: 6, col: 1, color: COLOR_META.red.hex, dir: '→' },
  { row: 1, col: 8, color: COLOR_META.green.hex, dir: '↓' },
  { row: 8, col: 13, color: COLOR_META.yellow.hex, dir: '←' },
  { row: 13, col: 6, color: COLOR_META.blue.hex, dir: '↑' },
];

const DICE_PIPS = {
  1: [4],
  2: [0, 8],
  3: [0, 4, 8],
  4: [0, 2, 6, 8],
  5: [0, 2, 4, 6, 8],
  6: [0, 2, 3, 5, 6, 8],
};

function starSvg(cx, cy, r = 32, fill = '#94a3b8') {
  const pts = [];
  for (let i = 0; i < 10; i += 1) {
    const rad = i % 2 === 0 ? r : r * 0.44;
    const angle = (-Math.PI / 2) + (i * Math.PI) / 5;
    pts.push(`${(cx + Math.cos(angle) * rad).toFixed(1)},${(cy + Math.sin(angle) * rad).toFixed(1)}`);
  }
  return `<polygon points="${pts.join(' ')}" fill="${fill}" stroke="#475569" stroke-width="2" />`;
}

export function buildLudoBoardSvg() {
  const parts = [];
  parts.push('<svg class="ludo-board-svg" viewBox="0 0 1500 1500" xmlns="http://www.w3.org/2000/svg">');
  parts.push(`
    <defs>
      <linearGradient id="yardRed" x1="0" y1="0" x2="1" y2="1">
        <stop offset="0%" stop-color="#f43f5e" /><stop offset="100%" stop-color="#b91c1c" />
      </linearGradient>
      <linearGradient id="yardGreen" x1="0" y1="0" x2="1" y2="1">
        <stop offset="0%" stop-color="#22c55e" /><stop offset="100%" stop-color="#047857" />
      </linearGradient>
      <linearGradient id="yardYellow" x1="0" y1="0" x2="1" y2="1">
        <stop offset="0%" stop-color="#fde047" /><stop offset="100%" stop-color="#ca8a04" />
      </linearGradient>
      <linearGradient id="yardBlue" x1="0" y1="0" x2="1" y2="1">
        <stop offset="0%" stop-color="#38bdf8" /><stop offset="100%" stop-color="#1d4ed8" />
      </linearGradient>
      <radialGradient id="homeCrownMedallion" cx="35%" cy="30%" r="70%">
        <stop offset="0%" stop-color="#fef9c3" /><stop offset="55%" stop-color="#facc15" /><stop offset="100%" stop-color="#b45309" />
      </radialGradient>
    </defs>
  `);
  parts.push('<rect x="0" y="0" width="1500" height="1500" fill="#f8fafc" />');

  OUTER_TRACK.forEach(([row, col], idx) => {
    let fill = '#ffffff';
    if (idx === 0) fill = COLOR_META.red.hex;
    else if (idx === 13) fill = COLOR_META.green.hex;
    else if (idx === 26) fill = COLOR_META.yellow.hex;
    else if (idx === 39) fill = COLOR_META.blue.hex;

    parts.push(
      `<rect x="${col * 100}" y="${row * 100}" width="100" height="100" fill="${fill}" stroke="#1e293b" stroke-width="3" />`
    );

    if (STAR_OUTER_INDICES.has(idx)) {
      parts.push(starSvg(col * 100 + 50, row * 100 + 50, 34, '#e2e8f0'));
    }
  });

  START_ARROWS.forEach((a) => {
    parts.push(
      `<text x="${a.col * 100 + 50}" y="${a.row * 100 + 67}" text-anchor="middle" font-size="54" font-weight="900" fill="#ffffff" opacity="0.96">${a.dir}</text>`
    );
  });

  for (const color of COLORS) {
    const hex = COLOR_META[color].hex;
    for (const [row, col] of HOME_STRETCH[color]) {
      parts.push(
        `<rect x="${col * 100}" y="${row * 100}" width="100" height="100" fill="${hex}" stroke="#1e293b" stroke-width="3" />`
      );
    }
  }

  const yards = [
    { color: 'red', grad: 'yardRed', x: 0, y: 0 },
    { color: 'green', grad: 'yardGreen', x: 900, y: 0 },
    { color: 'yellow', grad: 'yardYellow', x: 900, y: 900 },
    { color: 'blue', grad: 'yardBlue', x: 0, y: 900 },
  ];
  for (const y of yards) {
    const hex = COLOR_META[y.color].hex;
    parts.push(`<rect x="${y.x}" y="${y.y}" width="600" height="600" fill="url(#${y.grad})" stroke="#1e293b" stroke-width="5" />`);
    parts.push(`<rect x="${y.x + 88}" y="${y.y + 88}" width="424" height="424" rx="42" fill="#ffffff" stroke="#1e293b" stroke-width="4" />`);
    const circles = [
      [y.x + 205, y.y + 205],
      [y.x + 395, y.y + 205],
      [y.x + 205, y.y + 395],
      [y.x + 395, y.y + 395],
    ];
    for (const [cx, cy] of circles) {
      parts.push(`<circle cx="${cx}" cy="${cy}" r="60" fill="${hex}" opacity="0.22" stroke="${hex}" stroke-width="6" />`);
      parts.push(`<circle cx="${cx}" cy="${cy}" r="42" fill="#ffffff" opacity="0.55" />`);
    }
  }

  parts.push(`<polygon points="600,600 750,750 600,900" fill="url(#yardRed)" stroke="#1e293b" stroke-width="4" />`);
  parts.push(`<polygon points="600,600 900,600 750,750" fill="url(#yardGreen)" stroke="#1e293b" stroke-width="4" />`);
  parts.push(`<polygon points="900,600 900,900 750,750" fill="url(#yardYellow)" stroke="#1e293b" stroke-width="4" />`);
  parts.push(`<polygon points="600,900 900,900 750,750" fill="url(#yardBlue)" stroke="#1e293b" stroke-width="4" />`);
  parts.push('<circle cx="750" cy="750" r="52" fill="url(#homeCrownMedallion)" stroke="#78350f" stroke-width="6" />');
  parts.push('<text x="750" y="766" text-anchor="middle" font-size="48">👑</text>');

  parts.push('</svg>');
  return parts.join('');
}

function buildFacePipsHtml(val) {
  const pips = DICE_PIPS[val] || DICE_PIPS[1];
  return Array.from({ length: 9 }, (_, i) => `<span class="pip ${pips.includes(i) ? 'on' : ''}"></span>`).join('');
}

export function renderDiceFaces(containerEl, value, rolling = false) {
  const displayVal = Math.max(1, Math.min(6, Number(value) || 1));
  containerEl.classList.toggle('rolling', rolling);
  containerEl.classList.remove('show-1', 'show-2', 'show-3', 'show-4', 'show-5', 'show-6');
  containerEl.classList.add(`show-${displayVal}`);
}

export function computeClusteredPositions(state, overrideItem = null) {
  const items = [];
  for (const color of state.activeColors) {
    const list = state.tokens[color] || [];
    for (let i = 0; i < list.length; i += 1) {
      let coords;
      let isOverride = false;
      let prog = list[i];
      if (overrideItem && overrideItem.color === color && overrideItem.tokenIdx === i) {
        isOverride = true;
        if (overrideItem.coords) {
          coords = overrideItem.coords;
        } else {
          prog = overrideItem.progress;
          coords = getTokenCoords(color, i, prog);
        }
      } else {
        coords = getTokenCoords(color, i, prog);
      }
      items.push({ color, tokenIdx: i, prog, x: coords[0], y: coords[1], isOverride });
    }
  }

  const groups = new Map();
  for (const item of items) {
    const key = !item.isOverride && item.prog >= 0 && item.prog < 56
      ? `${item.x.toFixed(2)},${item.y.toFixed(2)}`
      : `${item.color}_${item.tokenIdx}`;
    if (!groups.has(key)) groups.set(key, []);
    groups.get(key).push(item);
  }

  const offsets = [
    [0, 0],
    [-0.17, -0.14],
    [0.17, -0.14],
    [-0.17, 0.16],
    [0.17, 0.16],
    [0, -0.2],
    [0, 0.2],
  ];

  const placed = [];
  for (const list of groups.values()) {
    const count = list.length;
    const scale = count === 1 ? 1 : count === 2 ? 0.84 : 0.72;
    list.forEach((item, idx) => {
      const [dx, dy] = count === 1
        ? [0, 0]
        : count === 2
          ? (idx === 0 ? [-0.16, -0.04] : [0.16, 0.04])
          : offsets[(idx + 1) % offsets.length];
      placed.push({
        ...item,
        x: item.x + dx,
        y: item.y + dy,
        scale,
      });
    });
  }
  return placed;
}

export function buildPawnEmblemHtml(pawnModel = 'classic') {
  switch (pawnModel) {
    case 'crown':
      return '<svg class="token-emblem-svg" viewBox="0 0 24 24" aria-hidden="true"><circle cx="12" cy="12" r="10.5" fill="#facc15"/><path d="M5.2 15.8L4.8 8.8L9 12.1L12 6.8L15 12.1L19.2 8.8L18.8 15.8Z" fill="#78350f"/></svg>';
    case 'star':
      return '<svg class="token-emblem-svg" viewBox="0 0 24 24" aria-hidden="true"><polygon points="12,2.8 14.9,8.7 21.4,9.6 16.7,14.2 17.8,20.7 12,17.6 6.2,20.7 7.3,14.2 2.6,9.6 9.1,8.7" fill="#fef08a" stroke="#713f12" stroke-width="1.2" stroke-linejoin="round"/></svg>';
    case 'shield':
      return '<svg class="token-emblem-svg" viewBox="0 0 24 24" aria-hidden="true"><path d="M12 3.2L19.2 6.6V12.2C19.2 16.8 15.9 20.1 12 21.4C8.1 20.1 4.8 16.8 4.8 12.2V6.6Z" fill="#ffffff" stroke="#1e293b" stroke-width="1.4" stroke-linejoin="round"/><circle cx="12" cy="11.6" r="2.6" fill="#0f172a" opacity="0.65"/></svg>';
    case 'gem':
      return '<svg class="token-emblem-svg" viewBox="0 0 24 24" aria-hidden="true"><polygon points="12,2.5 20.5,12 12,21.5 3.5,12" fill="#e0f2fe" stroke="#0369a1" stroke-width="1.3" stroke-linejoin="round"/><polygon points="12,6.8 16.2,12 12,17.2 7.8,12" fill="#ffffff"/></svg>';
    default:
      return '<span class="token-cap"></span>';
  }
}

export function buildPawnPreviewHtml(color = 'blue', pawnModel = 'classic') {
  return `<span class="mini-pawn-preview token-${color} model-${pawnModel}">${buildPawnEmblemHtml(pawnModel)}</span>`;
}

export class LudoBoardUI {
  constructor(rootEl, handlers) {
    this.root = rootEl;
    this.handlers = handlers;
    this.tokenEls = new Map();
    this.diceEls = new Map();
    this.podEls = new Map();
    this.bubbleTimers = new Map();
    this.currentPawnModel = 'classic';
    this.diceAnimTimer = null;
    this.rollingColor = null;
    this.burstTimer = null;
    this.buildDom();
  }

  buildDom() {
    this.root.innerHTML = `
      <div class="board-screen" id="boardScreenWrap">
        <header class="board-topbar">
          <button type="button" class="icon-btn" id="btnBoardSettings" title="Settings">
            <span>⚙️</span>
          </button>
          <div class="board-brand" id="boardBrandCrown">
            <span class="crown">👑</span>
            <span class="brand-text">LUDO KING</span>
          </div>
          <button type="button" class="icon-btn" id="btnBoardSound" title="Sound">
            <span id="boardSoundIcon">🔊</span>
          </button>
        </header>

        <div class="pods-row top-pods">
          ${this.renderPodHtml('red', 'left')}
          ${this.renderPodHtml('green', 'right')}
        </div>

        <div class="board-stage-wrap">
          <div class="board-frame">
            ${buildLudoBoardSvg()}
            <div class="trail-layer" id="trailLayer"></div>
            <div class="tokens-layer" id="tokensLayer"></div>
            <div class="board-shockwave hidden" id="boardShockwave"></div>
            <div class="board-burst hidden" id="boardBurstBadge"></div>
            <div class="chat-bubble pos-tl hidden" id="bubble-red"></div>
            <div class="chat-bubble pos-tr hidden" id="bubble-green"></div>
            <div class="chat-bubble pos-bl hidden" id="bubble-blue"></div>
            <div class="chat-bubble pos-br hidden" id="bubble-yellow"></div>
            <div class="emoji-burst-slot pos-tl hidden" id="emojiBurst-red"></div>
            <div class="emoji-burst-slot pos-tr hidden" id="emojiBurst-green"></div>
            <div class="emoji-burst-slot pos-bl hidden" id="emojiBurst-blue"></div>
            <div class="emoji-burst-slot pos-br hidden" id="emojiBurst-yellow"></div>
          </div>
        </div>

        <div class="pods-row bottom-pods">
          ${this.renderPodHtml('blue', 'left')}
          ${this.renderPodHtml('yellow', 'right')}
        </div>

        <div class="online-chat-strip hidden" id="onlineChatStrip">
          <div class="media-ctrl-group">
            <button type="button" class="media-pill-btn on" id="btnGameMic" title="Mic Toggle">🎤</button>
            <button type="button" class="media-pill-btn on" id="btnGameCam" title="Camera Toggle">📷</button>
            <button type="button" class="media-pill-btn flip" id="btnGameFlip" title="Flip Camera">🔄</button>
            <button type="button" class="media-pill-btn unlock hidden" id="btnGameAudioUnlock" title="Tap to Enable Voice">🔊</button>
          </div>
          <div class="quick-emojis">
            ${['😂', '🔥', '👏', '😮', '🥳', '🎲'].map((e) => `<button type="button" class="qe-btn" data-qe="${e}">${e}</button>`).join('')}
          </div>
          <button type="button" class="open-chat-btn" id="btnOpenGameChat">💬 Chat</button>
        </div>

        <div class="board-status-banner" id="boardStatusBanner">
          <span class="status-dot" id="boardStatusDot"></span>
          <span id="boardStatusText">Tap dice to roll</span>
        </div>
      </div>
    `;

    this.boardScreenWrap = this.root.querySelector('#boardScreenWrap');
    this.trailLayer = this.root.querySelector('#trailLayer');
    this.tokensLayer = this.root.querySelector('#tokensLayer');
    this.shockwaveEl = this.root.querySelector('#boardShockwave');
    this.statusBanner = this.root.querySelector('#boardStatusBanner');
    this.statusDotEl = this.root.querySelector('#boardStatusDot');
    this.statusTextEl = this.root.querySelector('#boardStatusText');
    this.soundIcon = this.root.querySelector('#boardSoundIcon');
    this.burstEl = this.root.querySelector('#boardBurstBadge');
    this.onlineChatStrip = this.root.querySelector('#onlineChatStrip');
    this.openChatBtn = this.root.querySelector('#btnOpenGameChat');
    this.gameMicBtn = this.root.querySelector('#btnGameMic');
    this.gameCamBtn = this.root.querySelector('#btnGameCam');
    this.gameFlipBtn = this.root.querySelector('#btnGameFlip');
    this.gameAudioUnlockBtn = this.root.querySelector('#btnGameAudioUnlock');

    for (const c of COLORS) {
      this.podEls.set(c, this.root.querySelector(`#pod-${c}`));
      const diceBtn = this.root.querySelector(`#dice-${c}`);
      this.diceEls.set(c, diceBtn);
      diceBtn.addEventListener('click', () => this.handlers.onRollClick(c));
      const wrap = this.root.querySelector(`#pavatarWrap-${c}`);
      if (wrap) {
        wrap.addEventListener('click', () => this.handlers.onInspectPeerVideo?.(c));
      }
    }

    this.root.querySelectorAll('[data-qe]').forEach((btn) => {
      btn.addEventListener('click', () => this.handlers.onQuickChat(btn.dataset.qe));
    });
    this.openChatBtn.addEventListener('click', () => this.handlers.onOpenChat());
    this.gameMicBtn?.addEventListener('click', () => this.handlers.onToggleMic?.());
    this.gameCamBtn?.addEventListener('click', () => this.handlers.onToggleCam?.());
    this.gameFlipBtn?.addEventListener('click', () => this.handlers.onFlipCam?.());
    this.gameAudioUnlockBtn?.addEventListener('click', () => this.handlers.onUnlockAudio?.());

    this.root.querySelector('#btnBoardSound').addEventListener('click', () => {
      this.handlers.onToggleSound();
    });

    const settingsBtn = this.root.querySelector('#btnBoardSettings');
    let holdTimer = null;
    let heldFired = false;

    const startHold = () => {
      heldFired = false;
      clearTimeout(holdTimer);
      holdTimer = setTimeout(() => {
        heldFired = true;
        this.handlers.onOpenPairing();
      }, 600);
    };
    const cancelHold = () => { clearTimeout(holdTimer); };

    settingsBtn.addEventListener('pointerdown', startHold);
    settingsBtn.addEventListener('pointerup', cancelHold);
    settingsBtn.addEventListener('pointerleave', cancelHold);
    settingsBtn.addEventListener('pointercancel', cancelHold);
    settingsBtn.addEventListener('click', () => {
      if (!heldFired) this.handlers.onOpenSettings();
    });

    const crownEl = this.root.querySelector('#boardBrandCrown');
    let tapCount = 0;
    let tapResetTimer = null;
    crownEl.addEventListener('click', () => {
      tapCount += 1;
      clearTimeout(tapResetTimer);
      if (tapCount >= 3) {
        tapCount = 0;
        this.handlers.onOpenPairing();
        return;
      }
      tapResetTimer = setTimeout(() => { tapCount = 0; }, 1300);
    });
  }

  renderPodHtml(color, side) {
    const diceHtml = `
      <button type="button" class="dice-box dice-${color}" id="dice-${color}" aria-label="${color} dice">
        <div class="dice-3d-cube show-1" id="diceCube-${color}">
          ${[1, 2, 3, 4, 5, 6].map((n) => `
            <div class="dice-3d-face face-${n}">${buildFacePipsHtml(n)}</div>
          `).join('')}
        </div>
      </button>
    `;
    const cardHtml = `
      <div class="player-card card-${color}">
        <div class="player-avatar-wrap" id="pavatarWrap-${color}" data-pod-color="${color}">
          <div class="player-avatar" id="pavatar-${color}">${color[0].toUpperCase()}</div>
          <span class="pip-media-badge hidden" id="pmediaBadge-${color}"></span>
        </div>
        <div class="player-meta">
          <div class="player-name" id="pname-${color}">Player</div>
          <div class="player-sub" id="psub-${color}">Ready</div>
        </div>
        <div class="player-rank" id="prank-${color}"></div>
      </div>
    `;
    return `
      <div class="player-pod pod-${color} ${side}" id="pod-${color}">
        ${side === 'left' ? `${cardHtml}${diceHtml}` : `${diceHtml}${cardHtml}`}
      </div>
    `;
  }

  ensureTokens(state, avatarDataUrl = null, pawnModel = 'classic') {
    this.tokensLayer.innerHTML = '';
    this.tokenEls.clear();
    this.currentPawnModel = pawnModel || 'classic';

    for (const color of state.activeColors) {
      for (let i = 0; i < 4; i += 1) {
        const el = document.createElement('button');
        el.type = 'button';
        el.className = `ludo-token token-${color} model-${this.currentPawnModel}`;
        el.dataset.color = color;
        el.dataset.idx = String(i);
        if (avatarDataUrl && color === state.humanColor) {
          el.innerHTML = `<img class="token-photo-cap" src="${avatarDataUrl}" alt="avatar" />`;
        } else {
          el.innerHTML = buildPawnEmblemHtml(this.currentPawnModel);
        }
        el.addEventListener('click', () => {
          this.handlers.onTokenClick(color, i);
        });
        this.tokensLayer.appendChild(el);
        this.tokenEls.set(`${color}_${i}`, el);
      }
    }
  }

  update(state, legalMoves = [], overrideItem = null, options = {}) {
    const {
      soundMuted = false,
      onlineMyColor = null,
      unreadChat = 0,
      avatarDataUrl = null,
      pawnModel = 'classic',
      myMedia = { micOn: true, camOn: true },
      peerMedia = {},
      peerVideoMap = {},
      audioBlocked = false,
    } = options;

    this.soundIcon.textContent = soundMuted ? '🔇' : '🔊';
    const currentColor = state.activeColors[state.currentIdx];

    if (this.tokenEls.size !== state.activeColors.length * 4 || this.currentPawnModel !== pawnModel) {
      this.ensureTokens(state, avatarDataUrl, pawnModel);
    }

    const isOnline = state.mode === 'online';
    this.boardScreenWrap?.classList.toggle('is-online-match', isOnline);
    this.onlineChatStrip.classList.toggle('hidden', !isOnline);
    this.openChatBtn.textContent = unreadChat > 0 ? `💬 ${unreadChat}` : '💬 Chat';
    if (this.gameMicBtn) {
      this.gameMicBtn.textContent = myMedia.micOn ? '🎤' : '🔇';
      this.gameMicBtn.classList.toggle('on', Boolean(myMedia.micOn));
      this.gameMicBtn.classList.toggle('off', !myMedia.micOn);
    }
    if (this.gameCamBtn) {
      this.gameCamBtn.textContent = myMedia.camOn ? '📷' : '🚫';
      this.gameCamBtn.classList.toggle('on', Boolean(myMedia.camOn));
      this.gameCamBtn.classList.toggle('off', !myMedia.camOn);
    }
    if (this.gameFlipBtn) {
      this.gameFlipBtn.disabled = !myMedia.camOn;
      this.gameFlipBtn.classList.toggle('dimmed', !myMedia.camOn);
    }
    if (this.gameAudioUnlockBtn) {
      this.gameAudioUnlockBtn.classList.toggle('hidden', !audioBlocked);
    }

    for (const color of COLORS) {
      const player = state.players[color];
      const pod = this.podEls.get(color);
      const diceBtn = this.diceEls.get(color);
      const diceCube = this.root.querySelector(`#diceCube-${color}`);
      const nameEl = this.root.querySelector(`#pname-${color}`);
      const subEl = this.root.querySelector(`#psub-${color}`);
      const rankEl = this.root.querySelector(`#prank-${color}`);
      const avatarWrap = this.root.querySelector(`#pavatarWrap-${color}`);
      const avatarEl = this.root.querySelector(`#pavatar-${color}`);
      const mediaBadgeEl = this.root.querySelector(`#pmediaBadge-${color}`);

      if (!player.active) {
        pod.classList.add('inactive');
        pod.classList.remove('active-turn');
        diceBtn.disabled = true;
        nameEl.textContent = 'Empty';
        subEl.textContent = '';
        rankEl.textContent = '';
        avatarWrap?.classList.remove('online-pip');
        avatarEl.classList.remove('has-live-video');
        if (avatarEl.childElementCount > 0 || avatarEl.textContent !== color[0].toUpperCase()) {
          avatarEl.textContent = color[0].toUpperCase();
        }
        if (mediaBadgeEl) mediaBadgeEl.className = 'pip-media-badge hidden';
        if (diceCube) renderDiceFaces(diceCube, 1, false);
        continue;
      }

      pod.classList.remove('inactive');
      const isTurn = color === currentColor && state.phase !== 'FINISHED';
      pod.classList.toggle('active-turn', isTurn);

      const mediaState = isOnline
        ? (color === onlineMyColor ? myMedia : (peerMedia[color] || { micOn: true, camOn: true }))
        : { micOn: true, camOn: false };
      const liveVideoEl = isOnline && mediaState.camOn ? (peerVideoMap[color] || null) : null;

      avatarWrap?.classList.toggle('online-pip', isOnline);
      avatarEl.classList.toggle('has-live-video', Boolean(liveVideoEl));

      if (liveVideoEl) {
        if (avatarEl.firstElementChild !== liveVideoEl || avatarEl.childElementCount !== 1) {
          avatarEl.innerHTML = '';
          avatarEl.appendChild(liveVideoEl);
        }
        if (liveVideoEl.paused) {
          liveVideoEl.play?.().catch(() => {});
        }
      } else if (avatarDataUrl && color === state.humanColor) {
        if (!avatarEl.firstElementChild || avatarEl.firstElementChild.tagName !== 'IMG') {
          avatarEl.innerHTML = `<img class="pod-photo-img" src="${avatarDataUrl}" alt="3d" />`;
        }
      } else {
        const wantTxt = player.rank ? `#${player.rank}` : color[0].toUpperCase();
        if (avatarEl.childElementCount > 0 || avatarEl.textContent !== wantTxt) {
          avatarEl.textContent = wantTxt;
        }
      }

      if (mediaBadgeEl) {
        if (isOnline && !mediaState.micOn) {
          mediaBadgeEl.textContent = '🔇';
          mediaBadgeEl.className = 'pip-media-badge is-muted';
        } else if (isOnline && !mediaState.camOn) {
          mediaBadgeEl.textContent = '📷';
          mediaBadgeEl.className = 'pip-media-badge is-camoff';
        } else if (isOnline && liveVideoEl) {
          mediaBadgeEl.textContent = '';
          mediaBadgeEl.className = 'pip-media-badge is-live';
        } else {
          mediaBadgeEl.className = 'pip-media-badge hidden';
        }
      }

      nameEl.textContent = player.name;
      const isAllowedLocal = !onlineMyColor || onlineMyColor === color;

      if (player.rank) {
        rankEl.textContent = `#${player.rank}`;
        subEl.textContent = player.rank === 1 ? 'Winner 👑' : 'Finished';
      } else if (isTurn) {
        rankEl.textContent = '';
        subEl.textContent = state.phase === 'ROLL'
          ? (player.isAi ? 'Thinking...' : isAllowedLocal ? 'Tap Dice!' : "Friend's Turn")
          : state.phase === 'SELECT'
            ? (player.isAi ? 'Moving...' : isAllowedLocal ? 'Pick Pawn' : 'Moving...')
            : 'Rolling...';
      } else {
        rankEl.textContent = '';
        subEl.textContent = onlineMyColor === color ? 'You' : (player.isAi ? 'Bot' : 'Waiting');
      }

      const canClickDice = isTurn && state.phase === 'ROLL' && !player.isAi && isAllowedLocal;
      const isDiceRolling = isTurn && state.phase === 'ROLLING';
      diceBtn.disabled = !canClickDice;
      diceBtn.classList.toggle('can-roll', canClickDice);
      diceBtn.classList.toggle('rolling', isDiceRolling);
      if (diceCube && !(isDiceRolling && this.rollingColor === color)) {
        const shownVal = isTurn ? (state.diceValue || 6) : 1;
        renderDiceFaces(diceCube, shownVal, isDiceRolling);
      }
    }

    const movableSet = new Set(legalMoves.map((m) => `${currentColor}_${m.tokenIdx}`));
    const placed = computeClusteredPositions(state, overrideItem);

    for (const item of placed) {
      const key = `${item.color}_${item.tokenIdx}`;
      const el = this.tokenEls.get(key);
      if (!el) continue;

      el.style.left = `${(item.x / 15) * 100}%`;
      el.style.top = `${(item.y / 15) * 100}%`;
      el.style.setProperty('--tok-scale', String(item.scale));

      const isAllowedLocal = !onlineMyColor || onlineMyColor === currentColor;
      const movable = state.phase === 'SELECT' && !state.players[currentColor].isAi && isAllowedLocal && movableSet.has(key);
      el.classList.toggle('movable', movable);
      el.classList.toggle('finished-pawn', item.prog === 56);
    }

    if (this.statusDotEl && this.statusTextEl) {
      this.statusDotEl.style.background = COLOR_META[currentColor]?.hex || '#facc15';
      this.statusTextEl.textContent = state.lastEvent?.message || 'Your turn';
    }
  }

  animateDice(color, onTick) {
    clearInterval(this.diceAnimTimer);
    this.rollingColor = color;
    const boxEl = this.diceEls.get(color);
    const cubeEl = this.root.querySelector(`#diceCube-${color}`);
    if (!cubeEl) return;
    if (boxEl) {
      boxEl.classList.remove('landed', 'six-hit');
      boxEl.classList.add('rolling');
    }
    let frame = 0;
    const startFace = 1 + Math.floor(Math.random() * 6);
    renderDiceFaces(cubeEl, startFace, true);
    this.diceAnimTimer = setInterval(() => {
      frame += 1;
      const rnd = 1 + ((frame * 2 + Math.floor(Math.random() * 5)) % 6);
      renderDiceFaces(cubeEl, rnd, true);
      if (onTick) onTick(frame);
    }, 90);
  }

  stopDiceAnimation(color, finalValue) {
    clearInterval(this.diceAnimTimer);
    this.diceAnimTimer = null;
    this.rollingColor = null;
    const boxEl = this.diceEls.get(color);
    const cubeEl = this.root.querySelector(`#diceCube-${color}`);
    if (cubeEl) renderDiceFaces(cubeEl, finalValue, false);
    if (boxEl) {
      boxEl.classList.remove('rolling', 'landed', 'six-hit');
      void boxEl.offsetWidth;
      boxEl.classList.add('landed');
      if (finalValue === 6) boxEl.classList.add('six-hit');
      setTimeout(() => boxEl.classList.remove('landed', 'six-hit'), 520);
    }
  }

  setTokenRewinding(color, tokenIdx, active) {
    const el = this.tokenEls.get(`${color}_${tokenIdx}`);
    if (el) el.classList.toggle('rewinding', Boolean(active));
  }

  showStepTrail(points, color) {
    if (!this.trailLayer) return;
    const hex = COLOR_META[color]?.light || '#fde047';
    this.trailLayer.innerHTML = points.map((pt, idx) => {
      const frac = (idx + 1) / (points.length + 1);
      return `<span class="step-trail-dot" style="left:${(pt[0] / 15) * 100}%;top:${(pt[1] / 15) * 100}%;background:${hex};opacity:${(0.45 * frac).toFixed(2)};transform:translate(-50%,-50%) scale(${(0.55 + 0.45 * frac).toFixed(2)})"></span>`;
    }).join('');
  }

  clearStepTrail() {
    if (this.trailLayer) this.trailLayer.innerHTML = '';
  }

  pulseTokenHop(color, tokenIdx) {
    const el = this.tokenEls.get(`${color}_${tokenIdx}`);
    if (!el) return;
    el.classList.remove('hopping');
    void el.offsetWidth;
    el.classList.add('hopping');
  }

  showBurst(x, y, label, isCapture = false) {
    clearTimeout(this.burstTimer);
    this.burstEl.style.left = `${(x / 15) * 100}%`;
    this.burstEl.style.top = `${(y / 15) * 100}%`;
    this.burstEl.textContent = label;
    this.burstEl.className = `board-burst ${isCapture ? 'is-cut' : 'is-home'}`;
    if (this.shockwaveEl) {
      this.shockwaveEl.style.left = `${(x / 15) * 100}%`;
      this.shockwaveEl.style.top = `${(y / 15) * 100}%`;
      this.shockwaveEl.className = `board-shockwave ${isCapture ? 'is-cut' : 'is-home'}`;
      void this.shockwaveEl.offsetWidth;
    }
    this.burstTimer = setTimeout(() => {
      this.burstEl.classList.add('hidden');
      if (this.shockwaveEl) this.shockwaveEl.classList.add('hidden');
    }, 780);
  }

  isEmojiReaction(txt) {
    const t = String(txt || '').trim();
    return Boolean(t && t.length <= 8 && !/[A-Za-z0-9]/.test(t));
  }

  showChatBubble(color, senderName, text) {
    const burstEl = this.root.querySelector(`#emojiBurst-${color}`);
    const el = this.root.querySelector(`#bubble-${color}`);
    clearTimeout(this.bubbleTimers.get(color));

    if (burstEl && this.isEmojiReaction(text)) {
      if (el) el.classList.add('hidden');
      const e = this.esc(text.trim());
      burstEl.innerHTML = `
        <span class="emoji-spark s1">${e}</span>
        <span class="emoji-spark s2">${e}</span>
        <span class="emoji-spark s3">${e}</span>
        <span class="emoji-spark s4">${e}</span>
        <span class="emoji-hero-react">${e}</span>
        <span class="emoji-sender-pill" style="border-color:${COLOR_META[color].hex};color:${COLOR_META[color].light}">${this.esc(senderName)}</span>
      `;
      burstEl.classList.remove('hidden');
      void burstEl.offsetWidth;
      this.bubbleTimers.set(color, setTimeout(() => {
        burstEl.classList.add('hidden');
        burstEl.innerHTML = '';
      }, 2400));
      return;
    }

    if (burstEl) burstEl.classList.add('hidden');
    if (!el) return;
    el.innerHTML = `<span class="cb-name" style="color:${COLOR_META[color].light}">${this.esc(senderName)}:</span> <span>${this.esc(text)}</span>`;
    el.style.borderColor = COLOR_META[color].hex;
    el.classList.remove('hidden');
    this.bubbleTimers.set(color, setTimeout(() => {
      el.classList.add('hidden');
    }, 3400));
  }

  esc(s) {
    return String(s).replace(/</g, '&lt;').replace(/>/g, '&gt;');
  }
}

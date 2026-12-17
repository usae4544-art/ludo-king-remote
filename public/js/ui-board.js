import {
  COLORS,
  COLOR_META,
  HOME_STRETCH,
  OUTER_TRACK,
  STAR_OUTER_INDICES,
  getTokenCoords,
} from './board.js';

const CORNER_ORDER = [
  { color: 'red', pos: 'top-left' },
  { color: 'green', pos: 'top-right' },
  { color: 'blue', pos: 'bottom-left' },
  { color: 'yellow', pos: 'bottom-right' },
];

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

/**
 * Generates crisp SVG markup for the classic 15x15 Ludo King board.
 */
export function buildLudoBoardSvg() {
  const parts = [];
  parts.push('<svg class="ludo-board-svg" viewBox="0 0 1500 1500" xmlns="http://www.w3.org/2000/svg">');
  parts.push('<rect x="0" y="0" width="1500" height="1500" fill="#ffffff" />');

  // Outer 52 cells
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
      parts.push(starSvg(col * 100 + 50, row * 100 + 50, 32, '#cbd5e1'));
    }
  });

  // Start cell arrows/stars
  START_ARROWS.forEach((a) => {
    parts.push(
      `<text x="${a.col * 100 + 50}" y="${a.row * 100 + 67}" text-anchor="middle" font-size="54" font-weight="900" fill="#ffffff" opacity="0.95">${a.dir}</text>`
    );
  });

  // 4 colored home stretch lanes
  for (const color of COLORS) {
    const hex = COLOR_META[color].hex;
    for (const [row, col] of HOME_STRETCH[color]) {
      parts.push(
        `<rect x="${col * 100}" y="${row * 100}" width="100" height="100" fill="${hex}" stroke="#1e293b" stroke-width="3" />`
      );
    }
  }

  // 4 Corner Yards (6x6 each)
  const yards = [
    { color: 'red', x: 0, y: 0 },
    { color: 'green', x: 900, y: 0 },
    { color: 'yellow', x: 900, y: 900 },
    { color: 'blue', x: 0, y: 900 },
  ];
  for (const y of yards) {
    const hex = COLOR_META[y.color].hex;
    parts.push(`<rect x="${y.x}" y="${y.y}" width="600" height="600" fill="${hex}" stroke="#1e293b" stroke-width="5" />`);
    parts.push(`<rect x="${y.x + 95}" y="${y.y + 95}" width="410" height="410" rx="34" fill="#ffffff" stroke="#1e293b" stroke-width="4" />`);
    const circles = [
      [y.x + 205, y.y + 205],
      [y.x + 395, y.y + 205],
      [y.x + 205, y.y + 395],
      [y.x + 395, y.y + 395],
    ];
    for (const [cx, cy] of circles) {
      parts.push(`<circle cx="${cx}" cy="${cy}" r="58" fill="${hex}" opacity="0.22" stroke="${hex}" stroke-width="6" />`);
    }
  }

  // Center 3x3 Home Triangles
  parts.push(`<polygon points="600,600 750,750 600,900" fill="${COLOR_META.red.hex}" stroke="#1e293b" stroke-width="4" />`);
  parts.push(`<polygon points="600,600 900,600 750,750" fill="${COLOR_META.green.hex}" stroke="#1e293b" stroke-width="4" />`);
  parts.push(`<polygon points="900,600 900,900 750,750" fill="${COLOR_META.yellow.hex}" stroke="#1e293b" stroke-width="4" />`);
  parts.push(`<polygon points="600,900 900,900 750,750" fill="${COLOR_META.blue.hex}" stroke="#1e293b" stroke-width="4" />`);
  parts.push('<circle cx="750" cy="750" r="46" fill="#fef08a" stroke="#b45309" stroke-width="6" />');
  parts.push('<text x="750" y="766" text-anchor="middle" font-size="46">👑</text>');

  parts.push('</svg>');
  return parts.join('');
}

export function renderDiceFaces(containerEl, value, rolling = false) {
  const displayVal = value || 1;
  const pips = DICE_PIPS[displayVal] || DICE_PIPS[1];
  containerEl.classList.toggle('rolling', rolling);
  containerEl.innerHTML = Array.from({ length: 9 }, (_, i) => {
    const active = pips.includes(i);
    return `<span class="pip ${active ? 'on' : ''}"></span>`;
  }).join('');
}

/**
 * Computes screen percentage positions with neat clustering when multiple tokens share a square.
 */
function computeClusteredPositions(state, overrideProgress = null) {
  const items = [];
  for (const color of state.activeColors) {
    const list = state.tokens[color];
    for (let i = 0; i < list.length; i += 1) {
      let prog = list[i];
      if (overrideProgress && overrideProgress.color === color && overrideProgress.tokenIdx === i) {
        prog = overrideProgress.progress;
      }
      const [x, y] = getTokenCoords(color, i, prog);
      items.push({ color, tokenIdx: i, prog, x, y });
    }
  }

  // Group tokens that sit on the exact same tile (on track/home stretch, not yard)
  const groups = new Map();
  for (const item of items) {
    const key = item.prog >= 0 && item.prog < 56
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

export class LudoBoardUI {
  constructor(rootEl, handlers) {
    this.root = rootEl;
    this.handlers = handlers;
    this.tokenEls = new Map();
    this.diceEls = new Map();
    this.podEls = new Map();
    this.diceAnimTimer = null;
    this.buildDom();
  }

  buildDom() {
    this.root.innerHTML = `
      <div class="board-screen">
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
            <div class="tokens-layer" id="tokensLayer"></div>
          </div>
        </div>

        <div class="pods-row bottom-pods">
          ${this.renderPodHtml('blue', 'left')}
          ${this.renderPodHtml('yellow', 'right')}
        </div>

        <div class="board-status-banner" id="boardStatusBanner">Tap dice to roll</div>
      </div>
    `;

    this.tokensLayer = this.root.querySelector('#tokensLayer');
    this.statusBanner = this.root.querySelector('#boardStatusBanner');
    this.soundIcon = this.root.querySelector('#boardSoundIcon');

    for (const c of COLORS) {
      this.podEls.set(c, this.root.querySelector(`#pod-${c}`));
      const diceBtn = this.root.querySelector(`#dice-${c}`);
      this.diceEls.set(c, diceBtn);
      diceBtn.addEventListener('click', () => this.handlers.onRollClick(c));
    }

    this.root.querySelector('#btnBoardSound').addEventListener('click', () => {
      this.handlers.onToggleSound();
    });

    // Secret pairing reveal gesture: long-press Settings (600ms) OR tap Crown 3 times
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
    const cancelHold = () => {
      clearTimeout(holdTimer);
    };

    settingsBtn.addEventListener('pointerdown', startHold);
    settingsBtn.addEventListener('pointerup', cancelHold);
    settingsBtn.addEventListener('pointerleave', cancelHold);
    settingsBtn.addEventListener('pointercancel', cancelHold);
    settingsBtn.addEventListener('click', () => {
      if (heldFired) return;
      this.handlers.onOpenSettings();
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
      tapResetTimer = setTimeout(() => {
        tapCount = 0;
      }, 1300);
    });
  }

  renderPodHtml(color, side) {
    const diceHtml = `
      <button type="button" class="dice-box dice-${color}" id="dice-${color}" aria-label="${color} dice">
        <div class="dice-face" id="diceFace-${color}"></div>
      </button>
    `;
    const cardHtml = `
      <div class="player-card card-${color}">
        <div class="player-avatar">${color[0].toUpperCase()}</div>
        <div class="player-meta">
          <div class="player-name" id="pname-${color}">Player</div>
          <div class="player-sub" id="psub-${color}">Ready</div>
        </div>
        <div class="player-rank" id="prank-${color}"></div>
      </div>
    `;
    return `
      <div class="player-pod ${side}" id="pod-${color}">
        ${side === 'left' ? `${cardHtml}${diceHtml}` : `${diceHtml}${cardHtml}`}
      </div>
    `;
  }

  ensureTokens(state) {
    this.tokensLayer.innerHTML = '';
    this.tokenEls.clear();

    for (const color of state.activeColors) {
      for (let i = 0; i < 4; i += 1) {
        const el = document.createElement('button');
        el.type = 'button';
        el.className = `ludo-token token-${color}`;
        el.dataset.color = color;
        el.dataset.idx = String(i);
        el.innerHTML = '<span class="token-cap"></span>';
        el.addEventListener('click', () => {
          this.handlers.onTokenClick(color, i);
        });
        this.tokensLayer.appendChild(el);
        this.tokenEls.set(`${color}_${i}`, el);
      }
    }
  }

  update(state, legalMoves = [], overrideProgress = null, soundMuted = false) {
    this.soundIcon.textContent = soundMuted ? '🔇' : '🔊';
    const currentColor = state.activeColors[state.currentIdx];

    if (this.tokenEls.size !== state.activeColors.length * 4) {
      this.ensureTokens(state);
    }

    // Update corner pods & dice
    for (const color of COLORS) {
      const player = state.players[color];
      const pod = this.podEls.get(color);
      const diceBtn = this.diceEls.get(color);
      const diceFace = this.root.querySelector(`#diceFace-${color}`);
      const nameEl = this.root.querySelector(`#pname-${color}`);
      const subEl = this.root.querySelector(`#psub-${color}`);
      const rankEl = this.root.querySelector(`#prank-${color}`);

      if (!player.active) {
        pod.classList.add('inactive');
        pod.classList.remove('active-turn');
        diceBtn.disabled = true;
        nameEl.textContent = 'Empty';
        subEl.textContent = '';
        rankEl.textContent = '';
        renderDiceFaces(diceFace, 1, false);
        continue;
      }

      pod.classList.remove('inactive');
      const isTurn = color === currentColor && state.phase !== 'FINISHED';
      pod.classList.toggle('active-turn', isTurn);

      nameEl.textContent = player.name;
      if (player.rank) {
        rankEl.textContent = `#${player.rank}`;
        subEl.textContent = player.rank === 1 ? 'Winner 👑' : 'Finished';
      } else if (isTurn) {
        rankEl.textContent = '';
        subEl.textContent = state.phase === 'ROLL'
          ? (player.isAi ? 'Thinking...' : 'Tap Dice!')
          : state.phase === 'SELECT'
            ? (player.isAi ? 'Moving...' : 'Pick Pawn')
            : 'Rolling...';
      } else {
        rankEl.textContent = '';
        subEl.textContent = player.isAi ? 'Bot' : 'Waiting';
      }

      const canClickDice = isTurn && state.phase === 'ROLL' && !player.isAi;
      diceBtn.disabled = !canClickDice;
      diceBtn.classList.toggle('can-roll', canClickDice);
      const shownVal = isTurn ? (state.diceValue || 6) : 1;
      renderDiceFaces(diceFace, shownVal, isTurn && state.phase === 'ROLLING');
    }

    // Update token positions & legal highlight
    const movableSet = new Set(legalMoves.map((m) => `${currentColor}_${m.tokenIdx}`));
    const placed = computeClusteredPositions(state, overrideProgress);

    for (const item of placed) {
      const key = `${item.color}_${item.tokenIdx}`;
      const el = this.tokenEls.get(key);
      if (!el) continue;

      el.style.left = `${(item.x / 15) * 100}%`;
      el.style.top = `${(item.y / 15) * 100}%`;
      el.style.setProperty('--tok-scale', String(item.scale));

      const movable = state.phase === 'SELECT' && !state.players[currentColor].isAi && movableSet.has(key);
      el.classList.toggle('movable', movable);
      el.classList.toggle('finished-pawn', item.prog === 56);
    }

    // Status banner
    this.statusBanner.textContent = state.lastEvent?.message || 'Your turn';
  }

  animateDice(color, onTick) {
    clearInterval(this.diceAnimTimer);
    const faceEl = this.root.querySelector(`#diceFace-${color}`);
    if (!faceEl) return;
    let frame = 0;
    this.diceAnimTimer = setInterval(() => {
      frame += 1;
      const rnd = 1 + ((frame * 2 + Math.floor(Math.random() * 5)) % 6);
      renderDiceFaces(faceEl, rnd, true);
      if (onTick) onTick(frame);
    }, 85);
  }

  stopDiceAnimation(color, finalValue) {
    clearInterval(this.diceAnimTimer);
    const faceEl = this.root.querySelector(`#diceFace-${color}`);
    if (faceEl) renderDiceFaces(faceEl, finalValue, false);
  }

  pulseTokenHop(color, tokenIdx) {
    const el = this.tokenEls.get(`${color}_${tokenIdx}`);
    if (!el) return;
    el.classList.remove('hopping');
    void el.offsetWidth;
    el.classList.add('hopping');
  }
}

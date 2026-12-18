import {
  COLORS,
  getDefaultActiveColors,
  getOuterIndex,
  isSafeOuterIndex,
} from './board.js';

export const DEFAULT_NAMES = {
  blue: 'Player 1',
  red: 'Player 2',
  green: 'Player 3',
  yellow: 'Player 4',
};

function fairDieRoll() {
  if (typeof crypto !== 'undefined' && crypto.getRandomValues) {
    const arr = new Uint32Array(1);
    crypto.getRandomValues(arr);
    return 1 + (arr[0] % 6);
  }
  return 1 + Math.floor(Math.random() * 6);
}

/**
 * Creates a fresh Ludo match state.
 */
export function createMatch(options = {}) {
  const playerCount = [2, 3, 4].includes(options.playerCount) ? options.playerCount : 4;
  const mode = ['ai', 'quick', 'online'].includes(options.mode) ? options.mode : 'pass';
  const difficulty = (options.difficulty === 'easy' || options.difficulty === 'casual') ? 'easy' : 'smart';
  const isQuick = mode === 'quick' || Boolean(options.quickRules);
  const activeColors = Array.isArray(options.activeColors) && options.activeColors.length >= 2
    ? options.activeColors.filter((c) => COLORS.includes(c))
    : getDefaultActiveColors(playerCount);

  const hasExplicitAi = options.aiColors instanceof Set || Array.isArray(options.aiColors);
  const explicitAiSet = hasExplicitAi ? new Set(options.aiColors) : null;

  const humanColor = explicitAiSet
    ? (activeColors.includes(options.humanColor) && !explicitAiSet.has(options.humanColor)
      ? options.humanColor
      : (activeColors.find((c) => !explicitAiSet.has(c)) || activeColors[0]))
    : (activeColors.includes(options.humanColor) ? options.humanColor : activeColors[0]);

  const useAi = mode === 'ai' || (mode === 'quick' && Boolean(options.quickWithBots));

  const players = {};
  const tokens = {};
  for (const color of COLORS) {
    const active = activeColors.includes(color);
    const isAi = active && (explicitAiSet ? explicitAiSet.has(color) : (useAi && color !== humanColor));
    const customName = options.names?.[color]?.trim();
    players[color] = {
      color,
      active,
      isAi,
      name: customName || (isAi ? `Bot ${color[0].toUpperCase()}${color.slice(1)}` : DEFAULT_NAMES[color]),
      rank: null,
    };
    tokens[color] = !active ? [] : isQuick ? [0, -1, -1, -1] : [-1, -1, -1, -1];
  }

  return {
    matchId: options.matchId || `m_${Date.now().toString(36)}`,
    mode,
    difficulty,
    playerCount: activeColors.length,
    activeColors,
    humanColor,
    threeSixesRule: options.threeSixesRule !== false,
    quickWinTargetCount: isQuick ? 1 : 4,
    players,
    tokens,
    currentIdx: 0,
    turnId: 1,
    phase: 'ROLL',
    diceValue: null,
    riggedDice: null,
    consecutiveSixes: 0,
    winners: [],
    lastEvent: { type: 'START', message: `${players[activeColors[0]].name}'s turn — Tap dice!` },
  };
}

export function getCurrentColor(state) {
  return state.activeColors[state.currentIdx] || state.activeColors[0];
}

export function getLegalMoves(state, color, roll) {
  if (!roll || roll < 1 || roll > 6) return [];
  const list = state.tokens[color] || [];
  const moves = [];

  for (let i = 0; i < list.length; i += 1) {
    const p = list[i];
    if (p === 56) continue;

    if (p === -1) {
      if (roll === 6) {
        moves.push({
          tokenIdx: i,
          fromProgress: -1,
          toProgress: 0,
          kind: 'unlock',
          captures: findCapturesAt(state, color, 0),
        });
      }
      continue;
    }

    const next = p + roll;
    if (next <= 56) {
      moves.push({
        tokenIdx: i,
        fromProgress: p,
        toProgress: next,
        kind: next === 56 ? 'home' : 'move',
        captures: next <= 50 ? findCapturesAt(state, color, next) : [],
      });
    }
  }

  return moves;
}

export function findCapturesAt(state, moverColor, progress) {
  const outerIdx = getOuterIndex(moverColor, progress);
  if (outerIdx === null || isSafeOuterIndex(outerIdx)) return [];

  const captured = [];
  for (const oppColor of state.activeColors) {
    if (oppColor === moverColor) continue;
    const oppTokens = state.tokens[oppColor];
    for (let i = 0; i < oppTokens.length; i += 1) {
      const oppProg = oppTokens[i];
      if (oppProg >= 0 && oppProg <= 50 && getOuterIndex(oppColor, oppProg) === outerIdx) {
        captured.push({ color: oppColor, tokenIdx: i });
      }
    }
  }
  return captured;
}

export function resolveDiceRoll(state, forcedRoll = null) {
  if (state.phase !== 'ROLL' && state.phase !== 'ROLLING') {
    throw new Error(`Cannot resolve roll during phase ${state.phase}`);
  }

  const color = getCurrentColor(state);
  let roll = state.riggedDice;
  if (roll == null) {
    roll = forcedRoll != null ? forcedRoll : fairDieRoll();
  }
  roll = Math.max(1, Math.min(6, Math.trunc(roll)));

  const nextSixes = roll === 6 ? state.consecutiveSixes + 1 : 0;
  const base = {
    ...state,
    diceValue: roll,
    riggedDice: null,
    consecutiveSixes: nextSixes,
  };

  if (state.threeSixesRule && nextSixes >= 3) {
    const advanced = advanceTurn(base, {
      type: 'THREE_SIXES',
      color,
      roll,
      message: `${state.players[color].name} rolled 3 sixes! Turn passed.`,
    });
    return { state: advanced, roll, legalMoves: [], threeSixesForfeit: true };
  }

  const legalMoves = getLegalMoves(base, color, roll);
  if (legalMoves.length === 0) {
    const advanced = advanceTurn(base, {
      type: 'NO_MOVES',
      color,
      roll,
      message: `${state.players[color].name} rolled ${roll} — no legal moves.`,
    });
    return { state: advanced, roll, legalMoves: [], threeSixesForfeit: false };
  }

  return {
    state: {
      ...base,
      phase: 'SELECT',
      lastEvent: {
        type: 'ROLLED',
        color,
        roll,
        message: `${state.players[color].name} rolled ${roll}`,
      },
    },
    roll,
    legalMoves,
    threeSixesForfeit: false,
  };
}

export function applyRemoteDiceOverride(state, turnId, value, expectedColor = null) {
  if (value < 1 || value > 6 || !Number.isInteger(value)) return { accepted: false, state };
  if (state.turnId !== turnId) return { accepted: false, state };
  if (state.phase !== 'ROLL' && state.phase !== 'ROLLING') return { accepted: false, state };
  const current = getCurrentColor(state);
  if (expectedColor && expectedColor !== current) return { accepted: false, state };
  return {
    accepted: true,
    state: { ...state, riggedDice: value },
  };
}

export function commitTokenMove(state, tokenIdx) {
  const color = getCurrentColor(state);
  const roll = state.diceValue;
  const legal = getLegalMoves(state, color, roll);
  const move = legal.find((m) => m.tokenIdx === tokenIdx);
  if (!move) {
    throw new Error(`Illegal move for ${color} token ${tokenIdx} with roll ${roll}`);
  }

  const nextTokens = {};
  for (const c of COLORS) {
    nextTokens[c] = [...state.tokens[c]];
  }
  nextTokens[color][tokenIdx] = move.toProgress;

  for (const cap of move.captures) {
    nextTokens[cap.color][cap.tokenIdx] = -1;
  }

  const nextPlayers = { ...state.players };
  const nextWinners = [...state.winners];
  const finishedCount = nextTokens[color].filter((p) => p === 56).length;
  const targetNeed = state.quickWinTargetCount || 4;
  const playerFinishedAll = finishedCount >= targetNeed;

  if (playerFinishedAll && !nextWinners.includes(color)) {
    nextWinners.push(color);
    nextPlayers[color] = {
      ...nextPlayers[color],
      rank: nextWinners.length,
    };
  }

  const remainingUnfinished = state.activeColors.filter((c) => !nextWinners.includes(c));
  if (remainingUnfinished.length <= 1) {
    if (remainingUnfinished.length === 1) {
      const lastColor = remainingUnfinished[0];
      if (!nextWinners.includes(lastColor)) {
        nextWinners.push(lastColor);
        nextPlayers[lastColor] = {
          ...nextPlayers[lastColor],
          rank: nextWinners.length,
        };
      }
    }
    return {
      ...state,
      tokens: nextTokens,
      players: nextPlayers,
      winners: nextWinners,
      phase: 'FINISHED',
      lastEvent: {
        type: 'MATCH_OVER',
        color,
        winners: nextWinners,
        captures: move.captures,
        reachedHome: move.kind === 'home',
        message: `${nextPlayers[nextWinners[0]].name} wins the match!`,
      },
    };
  }

  const bonusTurn = !playerFinishedAll && (
    roll === 6 || move.captures.length > 0 || move.kind === 'home'
  );

  const eventMsg = move.captures.length > 0
    ? `${nextPlayers[color].name} captured! Bonus roll!`
    : move.kind === 'home'
      ? `${nextPlayers[color].name} reached Home! Bonus roll!`
      : roll === 6 && !playerFinishedAll
        ? `${nextPlayers[color].name} rolled 6! Bonus roll!`
        : `${nextPlayers[color].name} moved`;

  const updated = {
    ...state,
    tokens: nextTokens,
    players: nextPlayers,
    winners: nextWinners,
  };

  if (bonusTurn) {
    return {
      ...updated,
      phase: 'ROLL',
      turnId: state.turnId + 1,
      riggedDice: null,
      lastEvent: {
        type: move.captures.length > 0 ? 'CAPTURE' : move.kind === 'home' ? 'HOME' : 'BONUS',
        color,
        move,
        captures: move.captures,
        reachedHome: move.kind === 'home',
        message: eventMsg,
      },
    };
  }

  return advanceTurn(updated, {
    type: playerFinishedAll ? 'PLAYER_FINISHED' : 'MOVED',
    color,
    move,
    captures: move.captures,
    reachedHome: move.kind === 'home',
    message: playerFinishedAll ? `${nextPlayers[color].name} finished #${nextPlayers[color].rank}!` : eventMsg,
  });
}

function advanceTurn(state, lastEvent) {
  const len = state.activeColors.length;
  let nextIdx = state.currentIdx;
  for (let step = 1; step <= len; step += 1) {
    const candidate = (state.currentIdx + step) % len;
    const c = state.activeColors[candidate];
    if (!state.winners.includes(c)) {
      nextIdx = candidate;
      break;
    }
  }

  return {
    ...state,
    currentIdx: nextIdx,
    turnId: state.turnId + 1,
    phase: 'ROLL',
    consecutiveSixes: 0,
    riggedDice: null,
    lastEvent,
  };
}

export function chooseBestAiMove(state, color, roll, difficulty = state?.difficulty || 'smart') {
  const legal = getLegalMoves(state, color, roll);
  if (legal.length === 0) return null;
  if (legal.length === 1) return legal[0];

  const isCasual = difficulty === 'easy' || difficulty === 'casual';
  if (isCasual) {
    const weighted = legal.map((m) => {
      let s = Math.random() * 45;
      if (m.captures.length > 0) s += 42;
      if (m.kind === 'home') s += 40;
      if (m.kind === 'unlock') s += 30;
      return { m, s };
    });
    weighted.sort((a, b) => b.s - a.s);
    return weighted[0].m;
  }

  let best = legal[0];
  let bestScore = -Infinity;

  for (const m of legal) {
    let score = 0;
    if (m.captures.length > 0) score += 140 * m.captures.length;
    if (m.kind === 'home') score += 110;
    if (m.kind === 'unlock') score += 75;

    const toOuter = m.toProgress <= 50 ? getOuterIndex(color, m.toProgress) : null;
    const fromOuter = m.fromProgress >= 0 && m.fromProgress <= 50 ? getOuterIndex(color, m.fromProgress) : null;

    if (toOuter !== null && isSafeOuterIndex(toOuter)) score += 35;
    if (fromOuter !== null && isSafeOuterIndex(fromOuter) && !(toOuter !== null && isSafeOuterIndex(toOuter))) {
      score -= 18;
    }
    if (m.toProgress > 50 && m.fromProgress <= 50) score += 45;

    if (fromOuter !== null && !isSafeOuterIndex(fromOuter) && countThreatsBehind(state, color, fromOuter) > 0) {
      score += 28;
    }
    if (toOuter !== null && !isSafeOuterIndex(toOuter) && countThreatsBehind(state, color, toOuter) > 0) {
      score -= 22;
    }

    score += Math.max(0, m.toProgress) * 0.6;

    if (score > bestScore) {
      bestScore = score;
      best = m;
    }
  }

  return best;
}

function countThreatsBehind(state, myColor, myOuterIdx) {
  let threats = 0;
  for (const oppColor of state.activeColors) {
    if (oppColor === myColor) continue;
    for (const p of state.tokens[oppColor]) {
      if (p < 0 || p > 50) continue;
      const oppIdx = getOuterIndex(oppColor, p);
      const dist = (myOuterIdx - oppIdx + 52) % 52;
      if (dist >= 1 && dist <= 6) threats += 1;
    }
  }
  return threats;
}

export function hasSingleDistinctMove(legalMoves) {
  if (legalMoves.length <= 1) return legalMoves.length === 1;
  const firstProg = legalMoves[0].fromProgress;
  return legalMoves.every((m) => m.fromProgress === firstProg);
}

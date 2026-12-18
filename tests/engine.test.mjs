import assert from 'node:assert/strict';
import test from 'node:test';
import {
  HOME_STRETCH,
  OUTER_TRACK,
  PAWN_MODELS,
  getOuterIndex,
  getTokenCoords,
  isSafeOuterIndex,
} from '../public/js/board.js';
import {
  applyRemoteDiceOverride,
  chooseBestAiMove,
  commitTokenMove,
  createMatch,
  getCurrentColor,
  getLegalMoves,
  resolveDiceRoll,
} from '../public/js/engine.js';

test('board geometry has 52 unique outer cells and 5 home stretch cells per color', () => {
  assert.equal(OUTER_TRACK.length, 52);
  const seen = new Set(OUTER_TRACK.map(([r, c]) => `${r},${c}`));
  assert.equal(seen.size, 52);

  for (const color of ['red', 'green', 'yellow', 'blue']) {
    assert.equal(HOME_STRETCH[color].length, 5);
  }
  assert.equal(getOuterIndex('blue', 0), 39);
  assert.equal(getOuterIndex('red', 0), 0);
  assert.equal(isSafeOuterIndex(8), true);
  assert.equal(isSafeOuterIndex(9), false);

  const [hx, hy] = getTokenCoords('blue', 0, 56);
  assert.ok(hx > 6 && hx < 9 && hy > 6 && hy < 9);
});

test('unlocking from yard requires 6 and gives bonus turn', () => {
  let state = createMatch({ playerCount: 3, mode: 'pass' });
  assert.equal(getCurrentColor(state), 'blue');

  const roll3 = resolveDiceRoll(state, 3);
  assert.equal(roll3.legalMoves.length, 0);
  assert.equal(getCurrentColor(roll3.state), 'red');

  // Back to fresh match, roll 6 for blue
  state = createMatch({ playerCount: 3, mode: 'pass' });
  const roll6 = resolveDiceRoll(state, 6);
  assert.equal(roll6.legalMoves.length, 4);
  const next = commitTokenMove(roll6.state, 0);
  assert.equal(next.tokens.blue[0], 0);
  assert.equal(getCurrentColor(next), 'blue'); // Bonus turn on 6
  assert.equal(next.turnId, 2);
});

test('capturing opponent on unsafe cell sends opponent to yard and grants bonus turn', () => {
  let state = createMatch({ playerCount: 2, activeColors: ['blue', 'green'] });
  // Place blue at progress 1 (outerIdx = 40) and green at progress 27 -> outerIdx = (13 + 27)%52 = 40!
  // Wait: place blue at progress 0 (outer 39) -> rolls 3 -> progress 3 (outer 42, unsafe).
  // Place green at progress 29 -> (13 + 29)%52 = 42!
  state.tokens.blue[0] = 0;
  state.tokens.green[0] = 29;
  state.diceValue = 3;
  state.phase = 'SELECT';

  const moves = getLegalMoves(state, 'blue', 3);
  assert.equal(moves[0].captures.length, 1);
  assert.equal(moves[0].captures[0].color, 'green');

  const after = commitTokenMove(state, 0);
  assert.equal(after.tokens.blue[0], 3);
  assert.equal(after.tokens.green[0], -1);
  assert.equal(getCurrentColor(after), 'blue'); // Bonus turn on capture
});

test('safe star cell protects opponent from capture', () => {
  let state = createMatch({ playerCount: 2, activeColors: ['blue', 'green'] });
  // Blue progress 8 -> (39 + 8)%52 = 47 (star!)
  // Green progress 34 -> (13 + 34)%52 = 47 (star!)
  state.tokens.blue[0] = 5;
  state.tokens.green[0] = 34;
  state.diceValue = 3;
  state.phase = 'SELECT';

  const moves = getLegalMoves(state, 'blue', 3);
  assert.equal(moves[0].captures.length, 0);
  const after = commitTokenMove(state, 0);
  assert.equal(after.tokens.green[0], 34);
  assert.equal(getCurrentColor(after), 'green'); // No capture, turn advances
});

test('three consecutive sixes forfeit rule passes turn', () => {
  let state = createMatch({ playerCount: 2, threeSixesRule: true });
  state.tokens.blue = [0, 1, 2, 3];

  let res = resolveDiceRoll(state, 6);
  state = commitTokenMove(res.state, 0);
  assert.equal(state.consecutiveSixes, 1);

  res = resolveDiceRoll(state, 6);
  state = commitTokenMove(res.state, 0);
  assert.equal(state.consecutiveSixes, 2);

  res = resolveDiceRoll(state, 6);
  assert.equal(res.threeSixesForfeit, true);
  assert.equal(getCurrentColor(res.state), 'green');
  assert.equal(res.state.consecutiveSixes, 0);
});

test('remote dice override honors matching turnId and ignores stale turnId', () => {
  let state = createMatch({ playerCount: 3 });
  assert.equal(state.turnId, 1);

  const stale = applyRemoteDiceOverride(state, 99, 6);
  assert.equal(stale.accepted, false);

  const ok = applyRemoteDiceOverride(state, 1, 5, 'blue');
  assert.equal(ok.accepted, true);
  assert.equal(ok.state.riggedDice, 5);

  // Rolling consumes riggedDice even if forcedRoll differs
  state = ok.state;
  state.tokens.blue[0] = 2;
  const rolled = resolveDiceRoll(state, 1);
  assert.equal(rolled.roll, 5);
  assert.equal(rolled.state.riggedDice, null);
});

test('finishing all 4 tokens crowns winner and completes 2-player match', () => {
  let state = createMatch({ playerCount: 2, activeColors: ['blue', 'green'] });
  state.tokens.blue = [56, 56, 56, 53];
  state.diceValue = 3;
  state.phase = 'SELECT';

  const after = commitTokenMove(state, 3);
  assert.equal(after.phase, 'FINISHED');
  assert.deepEqual(after.winners, ['blue', 'green']);
  assert.equal(after.players.blue.rank, 1);
});

test('AI prefers capturing move over ordinary advance', () => {
  const state = createMatch({ playerCount: 2, mode: 'ai', activeColors: ['blue', 'green'] });
  state.tokens.green = [27, 2, -1, -1];
  // Green token 0 at 27 -> +2 = 29 -> outer (13+29)%52 = 42
  state.tokens.blue = [3, -1, -1, -1]; // Blue at 3 -> outer 42 (unsafe)
  const pick = chooseBestAiMove(state, 'green', 2);
  assert.equal(pick.tokenIdx, 0);
  assert.equal(pick.captures.length, 1);
});

test('custom aiColors seat configuration, custom names, casual AI, and 5 pawn models work cleanly', () => {
  assert.deepEqual(PAWN_MODELS, ['classic', 'crown', 'star', 'shield', 'gem']);

  const match = createMatch({
    mode: 'ai',
    difficulty: 'easy',
    activeColors: ['red', 'blue', 'yellow'],
    aiColors: ['blue', 'yellow'],
    names: { red: 'Aarav', blue: 'AlphaBot', yellow: 'BetaBot' },
    quickRules: true,
  });

  assert.equal(match.difficulty, 'easy');
  assert.equal(match.humanColor, 'red');
  assert.equal(match.quickWinTargetCount, 1);
  assert.equal(match.players.red.isAi, false);
  assert.equal(match.players.red.name, 'Aarav');
  assert.equal(match.players.blue.isAi, true);
  assert.equal(match.players.blue.name, 'AlphaBot');
  assert.equal(match.players.yellow.isAi, true);
  assert.equal(match.players.yellow.name, 'BetaBot');

  const casualMove = chooseBestAiMove(match, 'blue', 4, 'easy');
  assert.ok(casualMove && casualMove.tokenIdx === 0);
});

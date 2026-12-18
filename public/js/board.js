export const COLORS = ['red', 'green', 'yellow', 'blue'];

export const PAWN_MODELS = ['classic', 'crown', 'star', 'shield', 'gem'];

export const PAWN_MODEL_META = {
  classic: { label: 'Classic', icon: '⚪' },
  crown: { label: 'Crown', icon: '👑' },
  star: { label: 'Star', icon: '⭐' },
  shield: { label: 'Knight', icon: '🛡️' },
  gem: { label: 'Diamond', icon: '💎' },
};

export const COLOR_META = {
  red: {
    label: 'RED',
    hex: '#e11d2e',
    dark: '#991b1b',
    light: '#fecaca',
    startOuterIdx: 0,
    corner: 'top-left',
  },
  green: {
    label: 'GREEN',
    hex: '#00a651',
    dark: '#166534',
    light: '#bbf7d0',
    startOuterIdx: 13,
    corner: 'top-right',
  },
  yellow: {
    label: 'YELLOW',
    hex: '#f5b800',
    dark: '#b45309',
    light: '#fef08a',
    startOuterIdx: 26,
    corner: 'bottom-right',
  },
  blue: {
    label: 'BLUE',
    hex: '#0088ee',
    dark: '#1d4ed8',
    light: '#bfdbfe',
    startOuterIdx: 39,
    corner: 'bottom-left',
  },
};

// 52 clockwise outer track cells as [row, col] in a 15x15 grid (0..14)
export const OUTER_TRACK = [
  [6, 1], [6, 2], [6, 3], [6, 4], [6, 5],
  [5, 6], [4, 6], [3, 6], [2, 6], [1, 6], [0, 6],
  [0, 7], [0, 8],
  [1, 8], [2, 8], [3, 8], [4, 8], [5, 8],
  [6, 9], [6, 10], [6, 11], [6, 12], [6, 13], [6, 14],
  [7, 14], [8, 14],
  [8, 13], [8, 12], [8, 11], [8, 10], [8, 9],
  [9, 8], [10, 8], [11, 8], [12, 8], [13, 8], [14, 8],
  [14, 7], [14, 6],
  [13, 6], [12, 6], [11, 6], [10, 6], [9, 6],
  [8, 5], [8, 4], [8, 3], [8, 2], [8, 1], [8, 0],
  [7, 0], [6, 0],
];

// 5-cell colored home stretch for each color (progress 51..55)
export const HOME_STRETCH = {
  red: [[7, 1], [7, 2], [7, 3], [7, 4], [7, 5]],
  green: [[1, 7], [2, 7], [3, 7], [4, 7], [5, 7]],
  yellow: [[7, 13], [7, 12], [7, 11], [7, 10], [7, 9]],
  blue: [[13, 7], [12, 7], [11, 7], [10, 7], [9, 7]],
};

// Safe outer track indices (4 start squares + 4 star squares)
export const SAFE_OUTER_INDICES = new Set([0, 8, 13, 21, 26, 34, 39, 47]);
export const STAR_OUTER_INDICES = new Set([8, 21, 34, 47]);

// Yard slot coordinates in continuous 0..15 grid space [x, y]
export const YARD_SLOTS = {
  red: [
    [2.05, 2.05],
    [3.95, 2.05],
    [2.05, 3.95],
    [3.95, 3.95],
  ],
  green: [
    [11.05, 2.05],
    [12.95, 2.05],
    [11.05, 3.95],
    [12.95, 3.95],
  ],
  yellow: [
    [11.05, 11.05],
    [12.95, 11.05],
    [11.05, 12.95],
    [12.95, 12.95],
  ],
  blue: [
    [2.05, 11.05],
    [3.95, 11.05],
    [2.05, 12.95],
    [3.95, 12.95],
  ],
};

// Finished token spots inside the center 3x3 home triangles [x, y]
export const HOME_FINISH_SLOTS = {
  red: [
    [6.42, 7.15],
    [6.42, 7.85],
    [6.78, 7.5],
    [6.22, 7.5],
  ],
  green: [
    [7.15, 6.42],
    [7.85, 6.42],
    [7.5, 6.78],
    [7.5, 6.22],
  ],
  yellow: [
    [8.58, 7.15],
    [8.58, 7.85],
    [8.22, 7.5],
    [8.78, 7.5],
  ],
  blue: [
    [7.15, 8.58],
    [7.85, 8.58],
    [7.5, 8.22],
    [7.5, 8.78],
  ],
};

/**
 * Converts a player's token progress (0..50) to its global 0..51 outer track index.
 * Returns null if token is in yard (-1) or home stretch/home (>= 51).
 */
export function getOuterIndex(color, progress) {
  if (progress < 0 || progress > 50) return null;
  return (COLOR_META[color].startOuterIdx + progress) % 52;
}

/**
 * Returns whether a given global outer track index is safe from capture.
 */
export function isSafeOuterIndex(outerIdx) {
  return outerIdx !== null && SAFE_OUTER_INDICES.has(outerIdx);
}

/**
 * Returns [x, y] in 0..15 board coordinate space for a token at any progress (-1..56).
 */
export function getTokenCoords(color, tokenIdx, progress) {
  if (progress < 0) {
    return YARD_SLOTS[color][tokenIdx];
  }
  if (progress <= 50) {
    const outerIdx = getOuterIndex(color, progress);
    const [row, col] = OUTER_TRACK[outerIdx];
    return [col + 0.5, row + 0.5];
  }
  if (progress <= 55) {
    const [row, col] = HOME_STRETCH[color][progress - 51];
    return [col + 0.5, row + 0.5];
  }
  return HOME_FINISH_SLOTS[color][tokenIdx];
}

/**
 * Returns ordered default seat colors for 2, 3, or 4 players matching Ludo King layout.
 */
export function getDefaultActiveColors(playerCount) {
  if (playerCount === 2) return ['blue', 'green'];
  if (playerCount === 3) return ['blue', 'red', 'green'];
  return ['blue', 'red', 'green', 'yellow'];
}

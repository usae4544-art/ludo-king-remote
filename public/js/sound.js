class SoundEngine {
  constructor() {
    this.ctx = null;
    this.muted = false;
  }

  setMuted(muted) {
    this.muted = Boolean(muted);
  }

  ensureCtx() {
    if (this.muted || typeof window === 'undefined') return null;
    const AudioCtx = window.AudioContext || window.webkitAudioContext;
    if (!AudioCtx) return null;
    if (!this.ctx) {
      this.ctx = new AudioCtx();
    }
    if (this.ctx.state === 'suspended') {
      this.ctx.resume().catch(() => {});
    }
    return this.ctx;
  }

  tone(freq, duration = 0.09, type = 'sine', gainPeak = 0.14, delay = 0) {
    const ctx = this.ensureCtx();
    if (!ctx) return;
    const now = ctx.currentTime + delay;
    const osc = ctx.createOscillator();
    const gain = ctx.createGain();
    osc.type = type;
    osc.frequency.setValueAtTime(freq, now);
    gain.gain.setValueAtTime(0.001, now);
    gain.gain.exponentialRampToValueAtTime(gainPeak, now + 0.01);
    gain.gain.exponentialRampToValueAtTime(0.001, now + duration);
    osc.connect(gain);
    gain.connect(ctx.destination);
    osc.start(now);
    osc.stop(now + duration + 0.02);
  }

  playDiceRoll() {
    const freqs = [240, 310, 270, 360, 290, 420];
    freqs.forEach((f, i) => {
      this.tone(f, 0.055, 'triangle', 0.1, i * 0.065);
    });
  }

  playHop(stepIndex = 0) {
    const base = 420 + (stepIndex % 5) * 45;
    this.tone(base, 0.075, 'sine', 0.14);
  }

  playUnlock() {
    this.tone(523.25, 0.09, 'triangle', 0.14, 0);
    this.tone(659.25, 0.12, 'triangle', 0.16, 0.07);
  }

  playCapture() {
    this.tone(360, 0.1, 'sawtooth', 0.14, 0);
    this.tone(220, 0.16, 'sawtooth', 0.16, 0.08);
    this.tone(587.33, 0.14, 'triangle', 0.14, 0.18);
  }

  playHome() {
    this.tone(523.25, 0.1, 'triangle', 0.15, 0);
    this.tone(659.25, 0.1, 'triangle', 0.15, 0.09);
    this.tone(783.99, 0.18, 'triangle', 0.18, 0.18);
  }

  playVictory() {
    [523.25, 659.25, 783.99, 1046.5].forEach((f, i) => {
      this.tone(f, 0.24, 'triangle', 0.18, i * 0.12);
    });
  }

  playRemoteTap() {
    this.tone(680, 0.045, 'sine', 0.08);
  }
}

export const sound = new SoundEngine();

export function triggerHaptic(ms = 18) {
  try {
    if (typeof window !== 'undefined' && window.AndroidBridge?.haptic) {
      window.AndroidBridge.haptic(ms);
      return;
    }
    if (typeof navigator !== 'undefined' && navigator.vibrate) {
      navigator.vibrate(ms);
    }
  } catch {}
}

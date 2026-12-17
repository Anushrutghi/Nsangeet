// DJ sound layer, synthesised locally with Web Audio. The songs themselves
// stream from YouTube's protected player (their audio can't be processed by
// any website), so everything here is *added on top*: one-shot FX
// (air horn, riser, boom, scratch, siren) and a drum "beat layer" with its
// own bass/treble EQ and tap-tempo sync.

export type BeatStyle = "house" | "dhol" | "trap";
export type FxName = "horn" | "riser" | "boom" | "scratch" | "siren";

export type BeatState = {
  on: boolean;
  bpm: number;
  style: BeatStyle;
  volume: number; // 0..1
  bass: number; // dB -12..12
  treble: number; // dB -12..12
  fxVolume: number; // 0..1
  beat: number; // increments every quarter note (for visuals)
};

let state: BeatState = {
  on: false,
  bpm: 120,
  style: "house",
  volume: 0.7,
  bass: 3,
  treble: 0,
  fxVolume: 0.8,
  beat: 0,
};
const SERVER_STATE = state;
const listeners = new Set<() => void>();
function set(p: Partial<BeatState>) {
  state = { ...state, ...p };
  listeners.forEach((l) => l());
}
export const beatStore = {
  subscribe(fn: () => void) {
    listeners.add(fn);
    return () => {
      listeners.delete(fn);
    };
  },
  get: () => state,
  server: () => SERVER_STATE,
};

// ---------- audio graph ----------

let ctx: AudioContext | null = null;
let fxBus: GainNode;
let beatBus: GainNode;
let bassEq: BiquadFilterNode;
let trebleEq: BiquadFilterNode;
let noiseBuf: AudioBuffer;

function audio(): AudioContext | null {
  if (typeof window === "undefined") return null;
  if (!ctx) {
    const AC = window.AudioContext ?? (window as unknown as { webkitAudioContext: typeof AudioContext }).webkitAudioContext;
    if (!AC) return null;
    ctx = new AC();
    const comp = ctx.createDynamicsCompressor();
    comp.threshold.value = -10;
    comp.ratio.value = 4;
    comp.connect(ctx.destination);
    fxBus = ctx.createGain();
    fxBus.gain.value = state.fxVolume;
    fxBus.connect(comp);
    trebleEq = ctx.createBiquadFilter();
    trebleEq.type = "highshelf";
    trebleEq.frequency.value = 3500;
    trebleEq.gain.value = state.treble;
    trebleEq.connect(comp);
    bassEq = ctx.createBiquadFilter();
    bassEq.type = "lowshelf";
    bassEq.frequency.value = 160;
    bassEq.gain.value = state.bass;
    bassEq.connect(trebleEq);
    beatBus = ctx.createGain();
    beatBus.gain.value = state.volume * 0.8;
    beatBus.connect(bassEq);
    noiseBuf = ctx.createBuffer(1, ctx.sampleRate * 2, ctx.sampleRate);
    const d = noiseBuf.getChannelData(0);
    for (let i = 0; i < d.length; i++) d[i] = Math.random() * 2 - 1;
  }
  if (ctx.state === "suspended") void ctx.resume();
  return ctx;
}

/** Call from a click/tap so browsers allow sound. */
export function unlockAudio() {
  audio();
}

function noise(c: AudioContext, t: number, dur: number) {
  const src = c.createBufferSource();
  src.buffer = noiseBuf;
  src.start(t, Math.random(), dur);
  return src;
}

function env(g: GainNode, t: number, a: number, peak: number, d: number) {
  g.gain.setValueAtTime(0.0001, t);
  g.gain.exponentialRampToValueAtTime(peak, t + a);
  g.gain.exponentialRampToValueAtTime(0.0001, t + a + d);
}

// ---------- one-shot FX ----------

export function fx(name: FxName, opts: { duration?: number; delay?: number } = {}) {
  const c = audio();
  if (!c) return;
  // `delay` lets callers land a hit exactly on a future beat (audio clock).
  const t = c.currentTime + 0.01 + Math.max(0, opts.delay ?? 0);
  if (name === "horn") {
    // "BAAP-BAP-BAAAAP": detuned saws through a nasal band-pass.
    const hits: [number, number][] = [
      [0, 0.28],
      [0.34, 0.14],
      [0.54, 0.7],
    ];
    for (const [off, dur] of hits) {
      const bp = c.createBiquadFilter();
      bp.type = "bandpass";
      bp.frequency.value = 1400;
      bp.Q.value = 0.9;
      const g = c.createGain();
      env(g, t + off, 0.015, 0.5, dur);
      bp.connect(g).connect(fxBus);
      for (const f of [466, 470, 932]) {
        const o = c.createOscillator();
        o.type = "sawtooth";
        o.frequency.setValueAtTime(f, t + off);
        o.frequency.linearRampToValueAtTime(f * 0.97, t + off + dur);
        o.connect(bp);
        o.start(t + off);
        o.stop(t + off + dur + 0.05);
      }
    }
  } else if (name === "riser") {
    const dur = opts.duration ?? 4;
    const n = noise(c, t, dur + 0.1);
    const hp = c.createBiquadFilter();
    hp.type = "bandpass";
    hp.Q.value = 2;
    hp.frequency.setValueAtTime(300, t);
    hp.frequency.exponentialRampToValueAtTime(9000, t + dur);
    const g = c.createGain();
    g.gain.setValueAtTime(0.0001, t);
    g.gain.exponentialRampToValueAtTime(0.45, t + dur);
    g.gain.linearRampToValueAtTime(0, t + dur + 0.08);
    n.connect(hp).connect(g).connect(fxBus);
    const o = c.createOscillator();
    o.type = "sine";
    o.frequency.setValueAtTime(180, t);
    o.frequency.exponentialRampToValueAtTime(1800, t + dur);
    const og = c.createGain();
    og.gain.setValueAtTime(0.0001, t);
    og.gain.exponentialRampToValueAtTime(0.12, t + dur);
    og.gain.linearRampToValueAtTime(0, t + dur + 0.05);
    o.connect(og).connect(fxBus);
    o.start(t);
    o.stop(t + dur + 0.1);
  } else if (name === "boom") {
    const o = c.createOscillator();
    o.type = "sine";
    o.frequency.setValueAtTime(110, t);
    o.frequency.exponentialRampToValueAtTime(32, t + 0.9);
    const g = c.createGain();
    env(g, t, 0.005, 1, 1.2);
    o.connect(g).connect(fxBus);
    o.start(t);
    o.stop(t + 1.3);
    const n = noise(c, t, 0.4);
    const lp = c.createBiquadFilter();
    lp.type = "lowpass";
    lp.frequency.setValueAtTime(3000, t);
    lp.frequency.exponentialRampToValueAtTime(120, t + 0.4);
    const ng = c.createGain();
    env(ng, t, 0.002, 0.5, 0.4);
    n.connect(lp).connect(ng).connect(fxBus);
  } else if (name === "scratch") {
    // Back-and-forth "wikka-wikka": noise through a swept band-pass.
    const dur = 0.6;
    const n = noise(c, t, dur);
    const bp = c.createBiquadFilter();
    bp.type = "bandpass";
    bp.Q.value = 6;
    const g = c.createGain();
    g.gain.setValueAtTime(0, t);
    for (let i = 0; i < 4; i++) {
      const s = t + i * 0.15;
      bp.frequency.setValueAtTime(i % 2 ? 2400 : 700, s);
      bp.frequency.exponentialRampToValueAtTime(i % 2 ? 700 : 2400, s + 0.13);
      g.gain.setValueAtTime(0.0001, s);
      g.gain.exponentialRampToValueAtTime(0.7, s + 0.02);
      g.gain.exponentialRampToValueAtTime(0.0001, s + 0.14);
    }
    n.connect(bp).connect(g).connect(fxBus);
  } else if (name === "siren") {
    const dur = 1.6;
    const o = c.createOscillator();
    o.type = "square";
    const lfo = c.createOscillator();
    lfo.frequency.value = 5;
    const depth = c.createGain();
    depth.gain.value = 300;
    lfo.connect(depth).connect(o.frequency);
    o.frequency.value = 900;
    const lp = c.createBiquadFilter();
    lp.type = "lowpass";
    lp.frequency.value = 2500;
    const g = c.createGain();
    g.gain.setValueAtTime(0.0001, t);
    g.gain.exponentialRampToValueAtTime(0.18, t + 0.05);
    g.gain.setValueAtTime(0.18, t + dur - 0.2);
    g.gain.exponentialRampToValueAtTime(0.0001, t + dur);
    o.connect(lp).connect(g).connect(fxBus);
    o.start(t);
    lfo.start(t);
    o.stop(t + dur);
    lfo.stop(t + dur);
  }
}

// ---------- beat layer ----------

// 16 steps per bar. Values are velocities (0 = rest).
const PATTERNS: Record<BeatStyle, { kick: number[]; clap: number[]; hat: number[]; tom?: number[] }> = {
  house: {
    kick: [1, 0, 0, 0, 1, 0, 0, 0, 1, 0, 0, 0, 1, 0, 0, 0],
    clap: [0, 0, 0, 0, 1, 0, 0, 0, 0, 0, 0, 0, 1, 0, 0, 0],
    hat: [0.2, 0.2, 0.8, 0.2, 0.2, 0.2, 0.8, 0.2, 0.2, 0.2, 0.8, 0.2, 0.2, 0.2, 0.8, 0.3],
  },
  // Madal/dhol-style syncopation for Nepali & Bollywood grooves.
  dhol: {
    kick: [1, 0, 0, 0.7, 0, 0, 1, 0, 0, 0, 0.7, 0, 1, 0, 0, 0],
    clap: [0, 0, 0, 0, 1, 0, 0, 0, 0, 0, 0, 0, 1, 0, 0, 0.5],
    hat: [0.5, 0, 0.3, 0, 0.5, 0, 0.3, 0.3, 0.5, 0, 0.3, 0, 0.5, 0, 0.3, 0.3],
    tom: [0, 0, 0.8, 0, 0, 0.6, 0, 0, 0, 0.8, 0, 0, 0, 0.6, 0, 0.8],
  },
  trap: {
    kick: [1, 0, 0, 0, 0, 0, 0, 0.8, 0, 0, 1, 0, 0, 0, 0, 0],
    clap: [0, 0, 0, 0, 0, 0, 0, 0, 1, 0, 0, 0, 0, 0, 0, 0],
    hat: [0.6, 0.3, 0.6, 0.3, 0.6, 0.3, 0.6, 0.6, 0.6, 0.3, 0.6, 0.3, 0.6, 0.6, 0.6, 0.6],
  },
};

function kick(c: AudioContext, t: number, v: number) {
  const o = c.createOscillator();
  o.frequency.setValueAtTime(150, t);
  o.frequency.exponentialRampToValueAtTime(42, t + 0.12);
  const g = c.createGain();
  env(g, t, 0.002, v, 0.35);
  o.connect(g).connect(beatBus);
  o.start(t);
  o.stop(t + 0.4);
}
function clap(c: AudioContext, t: number, v: number) {
  const bp = c.createBiquadFilter();
  bp.type = "bandpass";
  bp.frequency.value = 1500;
  bp.Q.value = 0.8;
  const g = c.createGain();
  g.gain.setValueAtTime(0.0001, t);
  for (const off of [0, 0.012, 0.024]) {
    g.gain.setValueAtTime(v * 0.6, t + off);
    g.gain.exponentialRampToValueAtTime(0.05, t + off + 0.01);
  }
  g.gain.exponentialRampToValueAtTime(0.0001, t + 0.22);
  noise(c, t, 0.25).connect(bp).connect(g).connect(beatBus);
}
function hat(c: AudioContext, t: number, v: number) {
  const hp = c.createBiquadFilter();
  hp.type = "highpass";
  hp.frequency.value = 7000;
  const g = c.createGain();
  env(g, t, 0.001, v * 0.35, 0.05);
  noise(c, t, 0.08).connect(hp).connect(g).connect(beatBus);
}
function tom(c: AudioContext, t: number, v: number) {
  const o = c.createOscillator();
  o.frequency.setValueAtTime(220, t);
  o.frequency.exponentialRampToValueAtTime(110, t + 0.2);
  const g = c.createGain();
  env(g, t, 0.003, v * 0.6, 0.25);
  o.connect(g).connect(beatBus);
  o.start(t);
  o.stop(t + 0.3);
}

let timer = 0;
let step = 0;
let nextTime = 0;

function schedule() {
  const c = ctx;
  if (!c) return;
  const sixteenth = 60 / state.bpm / 4;
  while (nextTime < c.currentTime + 0.12) {
    const p = PATTERNS[state.style];
    const s = step % 16;
    if (p.kick[s]) kick(c, nextTime, p.kick[s]);
    if (p.clap[s]) clap(c, nextTime, p.clap[s]);
    if (p.hat[s]) hat(c, nextTime, p.hat[s]);
    if (p.tom?.[s]) tom(c, nextTime, p.tom[s]);
    if (s % 4 === 0) {
      const delay = Math.max(0, (nextTime - c.currentTime) * 1000);
      window.setTimeout(() => set({ beat: state.beat + 1 }), delay);
    }
    nextTime += sixteenth;
    step++;
  }
}

export function setBeat(p: Partial<Omit<BeatState, "beat">>) {
  const c = audio();
  const was = state.on;
  set(p);
  if (c) {
    if (p.volume != null) beatBus.gain.setTargetAtTime(p.volume * 0.8, c.currentTime, 0.02);
    if (p.bass != null) bassEq.gain.setTargetAtTime(p.bass, c.currentTime, 0.02);
    if (p.treble != null) trebleEq.gain.setTargetAtTime(p.treble, c.currentTime, 0.02);
    if (p.fxVolume != null) fxBus.gain.setTargetAtTime(p.fxVolume, c.currentTime, 0.02);
  }
  if (state.on && !was && c) {
    step = 0;
    nextTime = c.currentTime + 0.05;
    timer = window.setInterval(schedule, 25);
  } else if (!state.on && was) {
    window.clearInterval(timer);
  }
}

/** Length of one bar (4 beats) of the beat layer, in seconds. */
export function barSeconds() {
  return (60 / state.bpm) * 4;
}

/**
 * Seconds from now until the beat layer's next bar downbeat, or null when
 * the beat isn't running. Used to drop songs exactly on the "one".
 */
export function secondsToNextBar(): number | null {
  const c = ctx;
  if (!c || !state.on) return null;
  const sixteenth = 60 / state.bpm / 4;
  // `step` is the next step to schedule, at `nextTime`.
  const stepNow = step - (nextTime - c.currentTime) / sixteenth;
  const barStep = Math.ceil(stepNow / 16 - 1e-6) * 16;
  return Math.max(0, nextTime + (barStep - step) * sixteenth - c.currentTime);
}

// Tap tempo: tap along to the song; the beat layer locks to your taps.
let taps: number[] = [];
export function tapTempo() {
  const c = audio();
  const now = performance.now();
  taps = taps.filter((t) => now - t < 2500);
  taps.push(now);
  if (taps.length >= 3) {
    const gaps = taps.slice(1).map((t, i) => t - taps[i]);
    const avg = gaps.reduce((a, b) => a + b, 0) / gaps.length;
    const bpm = Math.round(Math.min(170, Math.max(60, 60000 / avg)));
    set({ bpm });
  }
  // Re-align the downbeat to this tap.
  if (c && state.on) {
    step = 0;
    nextTime = c.currentTime + 0.02;
  }
}

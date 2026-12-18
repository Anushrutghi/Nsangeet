// Drop sounds for Auto Remix (a riser and a boom), synthesised locally with
// Web Audio and played on top of the songs, which stream from YouTube's player.

export type FxName = "riser" | "boom";

// ---------- audio graph ----------

let ctx: AudioContext | null = null;
let fxBus: GainNode;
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
    fxBus.gain.value = 0.8;
    fxBus.connect(comp);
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
  if (name === "riser") {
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
  }
}

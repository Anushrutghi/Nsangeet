"use client";

import { memo, useEffect, useState, useSyncExternalStore } from "react";
import { getEngine, type Side } from "../lib/engine";
import { beatStore, fx, setBeat, tapTempo, unlockAudio, type BeatStyle, type FxName } from "../lib/sfx";

const PADS: { id: FxName; label: string; key: string }[] = [
  { id: "horn", label: "Air Horn", key: "Q" },
  { id: "riser", label: "Riser", key: "W" },
  { id: "boom", label: "Boom", key: "E" },
  { id: "scratch", label: "Scratch", key: "R" },
  { id: "siren", label: "Siren", key: "T" },
];

/** Neon FX pads (also on keys Q W E R T). */
export const FxPads = memo(function FxPads({ compact = false }: { compact?: boolean }) {
  const [hit, setHit] = useState<{ id: FxName; n: number } | null>(null);
  const fire = (id: FxName) => {
    unlockAudio();
    fx(id, id === "riser" ? { duration: 3 } : {});
    setHit({ id, n: Date.now() });
  };
  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      const el = e.target as HTMLElement;
      if (el.tagName === "INPUT" && (el as HTMLInputElement).type !== "range") return;
      if (e.metaKey || e.ctrlKey || e.altKey || e.repeat) return;
      const pad = PADS.find((p) => p.key.toLowerCase() === e.key.toLowerCase());
      if (pad) fire(pad.id);
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, []);
  return (
    <div className={`pads ${compact ? "compact" : ""}`}>
      {PADS.map((p) => (
        <button
          key={hit?.id === p.id ? `${p.id}-${hit.n}` : p.id}
          type="button"
          className={`pad pad-${p.id} ${hit?.id === p.id ? "hit" : ""}`}
          onPointerDown={() => fire(p.id)}
        >
          <b>{p.label}</b>
          <kbd>{p.key}</kbd>
        </button>
      ))}
    </div>
  );
});

const STYLES: { id: BeatStyle; label: string }[] = [
  { id: "house", label: "House" },
  { id: "dhol", label: "Dhol" },
  { id: "trap", label: "Trap" },
];

/** Drum beat layered over the song, with its own EQ and tap tempo. */
export const BeatCard = memo(function BeatCard() {
  const b = useSyncExternalStore(beatStore.subscribe, beatStore.get, beatStore.server);
  return (
    <section className="beat-card">
      <header>
        <div>
          <h3>Beat layer</h3>
          <p>Adds a drum loop over the song. Tap along to sync it.</p>
        </div>
        <button
          type="button"
          className={`switch ${b.on ? "on" : ""}`}
          role="switch"
          aria-checked={b.on}
          onClick={() => setBeat({ on: !b.on })}
        >
          <i />
        </button>
      </header>
      <div className="beat-row">
        <div className="seg">
          {STYLES.map((s) => (
            <button key={s.id} type="button" className={b.style === s.id ? "on" : ""} onClick={() => setBeat({ style: s.id })}>
              {s.label}
            </button>
          ))}
        </div>
        <div className="bpm">
          <button type="button" onClick={() => setBeat({ bpm: Math.max(60, b.bpm - 1) })} aria-label="Slower">
            −
          </button>
          <span className={`bpm-num ${b.on && b.beat % 2 ? "tick" : ""}`}>
            {b.bpm}
            <small>BPM</small>
          </span>
          <button type="button" onClick={() => setBeat({ bpm: Math.min(170, b.bpm + 1) })} aria-label="Faster">
            +
          </button>
          <button type="button" className="tap" onPointerDown={() => tapTempo()}>
            TAP
          </button>
        </div>
      </div>
      <div className="eq-sliders">
        <Knob label="Beat vol" value={b.volume * 100} min={0} max={100} onChange={(v) => setBeat({ volume: v / 100 })} />
        <Knob label="Bass" value={b.bass} min={-12} max={12} unit="dB" onChange={(v) => setBeat({ bass: v })} />
        <Knob label="Treble" value={b.treble} min={-12} max={12} unit="dB" onChange={(v) => setBeat({ treble: v })} />
        <Knob label="FX vol" value={b.fxVolume * 100} min={0} max={100} onChange={(v) => setBeat({ fxVolume: v / 100 })} />
      </div>
    </section>
  );
});

function Knob({
  label,
  value,
  min,
  max,
  unit = "",
  onChange,
}: {
  label: string;
  value: number;
  min: number;
  max: number;
  unit?: string;
  onChange: (v: number) => void;
}) {
  return (
    <label className="vslider">
      <span className="vs-val">
        {unit === "dB" && value > 0 ? "+" : ""}
        {Math.round(value)}
        {unit}
      </span>
      <input
        type="range"
        min={min}
        max={max}
        value={value}
        onChange={(e) => onChange(+e.target.value)}
        onDoubleClick={() => onChange(unit === "dB" ? 0 : 70)}
        aria-label={label}
      />
      <span className="vs-label">{label}</span>
    </label>
  );
}

/** Song speed (YouTube playback rate; pitch is preserved). */
export function SpeedControl({ deck, rate }: { deck: Side; rate: number }) {
  const engine = getEngine();
  return (
    <div className="speed">
      <span>Song speed</span>
      <button type="button" onClick={() => engine.rate(deck, -1)} aria-label="Slower">
        −
      </button>
      <b>{Math.round(rate * 100)}%</b>
      <button type="button" onClick={() => engine.rate(deck, 1)} aria-label="Faster">
        +
      </button>
      <button type="button" className="reset" onClick={() => engine.rate(deck, 0)}>
        Reset
      </button>
    </div>
  );
}

/**
 * Animated light bars. Songs play inside YouTube's protected player, so this
 * is a visual show driven by playback (and the beat layer), not a meter.
 */
export const Visualizer = memo(function Visualizer({ playing, bars = 32 }: { playing: boolean; bars?: number }) {
  const b = useSyncExternalStore(beatStore.subscribe, beatStore.get, beatStore.server);
  return (
    <div className={`viz2 ${playing ? "on" : ""} ${b.on && b.beat % 2 ? "kick" : ""}`} aria-hidden="true">
      {Array.from({ length: bars }, (_, i) => (
        <span
          key={i}
          style={{
            animationDelay: `${-((i * 137) % 900)}ms`,
            animationDuration: `${420 + ((i * 89) % 520)}ms`,
          }}
        />
      ))}
    </div>
  );
});

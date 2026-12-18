"use client";

import { memo } from "react";
import { getEngine, type Side } from "../lib/engine";

/** Segmented choice: one puck slides to the picked option. */
export function Seg<T extends string | number>({
  options,
  value,
  onChange,
}: {
  options: { id: T; label: string }[];
  value: T;
  onChange: (id: T) => void;
}) {
  const i = options.findIndex((o) => o.id === value);
  return (
    <div className="seg" style={{ "--i": Math.max(0, i), "--n": options.length } as React.CSSProperties}>
      <i className="seg-puck" aria-hidden="true" />
      {options.map((o) => (
        <button
          key={o.id}
          type="button"
          className={o.id === value ? "on" : ""}
          aria-pressed={o.id === value}
          onClick={() => onChange(o.id)}
        >
          {o.label}
        </button>
      ))}
    </div>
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
 * is a visual show driven by playback, not a meter.
 */
export const Visualizer = memo(function Visualizer({ playing, bars = 32 }: { playing: boolean; bars?: number }) {
  return (
    <div className={`viz2 ${playing ? "on" : ""}`} aria-hidden="true">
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

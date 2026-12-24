"use client";

// The player's controls. The small player shows them too, so they are apart from the
// big one, which loads later.

import { useState } from "react";
import { formatTime } from "../lib/catalog";
import { getEngine, useEngine, type DeckState, type Repeat, type Side } from "../lib/engine";
import { setSettings } from "../lib/userdata";
import { NextIcon, PrevIcon, RepeatIcon, ShuffleIcon, VolumeIcon } from "./icons";

/** Seek slider that follows a deck's clock without re-rendering its parent. */
export function DeckSeek({ side, active = true }: { side: Side; active?: boolean }) {
  const { time, duration } = useEngine(active).decks[side];
  const [drag, setDrag] = useState<number | null>(null);
  const shown = drag ?? time;
  const pct = duration > 0 ? Math.min(100, (shown / duration) * 100) : 0;
  const drop = () => {
    if (drag != null) getEngine().seek(side, drag);
    setDrag(null);
  };
  return (
    <div className="seek" onClick={(e) => e.stopPropagation()}>
      <span>{formatTime(shown)}</span>
      <input
        type="range"
        min={0}
        max={Math.max(1, Math.round(duration * 10))}
        value={Math.round(shown * 10)}
        style={{ "--pct": `${pct}%` } as React.CSSProperties}
        onChange={(e) => setDrag(+e.target.value / 10)}
        onPointerUp={drop}
        onKeyUp={drop}
        aria-label="Seek"
        aria-valuetext={formatTime(shown)}
      />
      <span>{formatTime(duration)}</span>
    </div>
  );
}

export function Volume({ value }: { value: number }) {
  return (
    <label className="volume" onClick={(e) => e.stopPropagation()}>
      <VolumeIcon />
      <input
        type="range"
        className="slider"
        min={0}
        max={100}
        value={Math.round(value * 100)}
        style={{ "--pct": `${value * 100}%` } as React.CSSProperties}
        aria-label="Volume"
        onChange={(e) => setSettings({ volume: +e.target.value / 100 })}
      />
    </label>
  );
}

export function Transport({
  deck,
  side,
  shuffle,
  repeat,
  large = false,
}: {
  deck: DeckState;
  side: Side;
  shuffle: boolean;
  repeat: Repeat;
  large?: boolean;
}) {
  const engine = getEngine();
  const skip = large ? 34 : 24;
  return (
    <div className={`transport ${large ? "large" : ""}`} onClick={(e) => e.stopPropagation()}>
      <button
        type="button"
        className={`icon-btn extra ${shuffle ? "on" : ""}`}
        aria-label="Shuffle"
        aria-pressed={shuffle}
        onClick={() => engine.setShuffle(!shuffle)}
      >
        <ShuffleIcon size={20} />
      </button>
      <button type="button" className="icon-btn extra" aria-label="Previous" onClick={() => engine.prev()}>
        <PrevIcon size={skip} />
      </button>
      <button
        type="button"
        className={`play ${deck.playing ? "playing" : ""} ${deck.buffering ? "loading" : ""}`}
        aria-label={deck.playing ? "Pause" : "Play"}
        onClick={() => engine.toggle(side)}
      >
        <span className="play-icon" />
      </button>
      <button type="button" className="icon-btn" aria-label="Next" onClick={() => engine.next()}>
        <NextIcon size={skip} />
      </button>
      <button
        type="button"
        className={`icon-btn extra ${repeat !== "off" ? "on" : ""}`}
        aria-label={repeat === "off" ? "Repeat: off" : repeat === "all" ? "Repeat: whole list" : "Repeat: this song"}
        onClick={() => engine.setRepeat(repeat === "off" ? "all" : repeat === "all" ? "one" : "off")}
      >
        <RepeatIcon size={20} one={repeat === "one"} />
      </button>
    </div>
  );
}

"use client";

import { memo, useMemo } from "react";
import { LANG_SHORT, formatTime, thumb, type Track } from "../lib/catalog";
import { NextIcon, PauseIcon, PlayIcon, PrevIcon } from "./icons";

export type DeckView = {
  track: Track | null;
  playing: boolean;
  buffering: boolean;
  time: number;
  duration: number;
  rate: number;
  volume: number; // 0..1 channel fader
  cues: (number | null)[];
};

type Props = {
  side: 0 | 1;
  deck: DeckView;
  live: boolean;
  gain: number; // effective output 0..1 (for the meter)
  onToggle: (d: 0 | 1) => void;
  onSeek: (d: 0 | 1, t: number) => void;
  onCue: (d: 0 | 1, i: number, clear: boolean) => void;
  onRate: (d: 0 | 1, dir: -1 | 0 | 1) => void;
  onVolume: (d: 0 | 1, v: number) => void;
  onSkip: (d: 0 | 1, dir: -1 | 1) => void;
};

// Deterministic pseudo-waveform per track (decorative; YouTube audio is
// cross-origin so real analysis isn't possible). Stable across renders.
function waveform(seed: string, n = 96) {
  let h = 2166136261;
  for (let i = 0; i < seed.length; i++) h = Math.imul(h ^ seed.charCodeAt(i), 16777619);
  const out: number[] = [];
  for (let i = 0; i < n; i++) {
    h = Math.imul(h ^ (h >>> 13), 1274126177);
    const r = ((h >>> 0) % 1000) / 1000;
    const env = 0.55 + 0.45 * Math.sin((i / n) * Math.PI); // louder mid-song
    out.push(0.18 + 0.82 * env * (0.45 + 0.55 * r));
  }
  return out;
}

/** The bars never change during a song; progress is a clip over a second copy. */
const WaveBars = memo(function WaveBars({ bars }: { bars: number[] }) {
  return bars.map((h, i) => <span key={i} style={{ height: `${h * 100}%` }} />);
});

function Deck({ side, deck, live, gain, onToggle, onSeek, onCue, onRate, onVolume, onSkip }: Props) {
  const { track, playing, buffering, time, duration, rate, volume, cues } = deck;
  const label = side === 0 ? "A" : "B";
  const bars = useMemo(() => waveform(track?.id ?? "empty"), [track?.id]);
  const progress = duration > 0 ? Math.min(1, time / duration) : 0;
  const remaining = Math.max(0, duration - time);

  const seekFromPointer = (e: React.PointerEvent<HTMLDivElement>) => {
    if (!duration) return;
    const r = e.currentTarget.getBoundingClientRect();
    onSeek(side, Math.min(1, Math.max(0, (e.clientX - r.left) / r.width)) * duration);
  };

  return (
    <section className={`deck deck-${label.toLowerCase()} ${live ? "live" : ""}`}>
      <header className="deck-head">
        <span className="deck-letter">{label}</span>
        <span className={`deck-status ${playing ? "on" : ""}`}>
          {buffering ? "LOADING" : playing ? (live ? "ON AIR" : "PLAYING") : track ? "CUED" : "EMPTY"}
        </span>
        <span className="deck-bpm" title="Playback tempo">
          {Math.round(rate * 100)}%
        </span>
      </header>

      <div className="deck-body">
        <div
          className={`vinyl ${playing ? "spin" : ""}`}
          style={{ animationDuration: `${1.8 / rate}s` }}
          onClick={() => track && onToggle(side)}
          role="button"
          aria-label={playing ? `Pause deck ${label}` : `Play deck ${label}`}
        >
          <div className="vinyl-grooves" />
          {track ? (
            // eslint-disable-next-line @next/next/no-img-element
            <img className="vinyl-label" src={thumb(track, "hq")} alt="" />
          ) : (
            <div className="vinyl-label blank">{label}</div>
          )}
          <div className="vinyl-spindle" />
        </div>

        <div className="deck-info">
          {track ? (
            <>
              <div className="deck-title" title={track.title}>
                {track.title}
              </div>
              <div className="deck-artist">
                {track.artist} <span className={`lang-badge ${track.lang}`}>{LANG_SHORT[track.lang]}</span>
              </div>
            </>
          ) : (
            <>
              <div className="deck-title dim">Deck {label} empty</div>
              <div className="deck-artist">Pick a song from the library</div>
            </>
          )}
          <div className="deck-times">
            <span>{formatTime(time)}</span>
            <span className={remaining < 20 && duration > 0 ? "warn" : ""}>−{formatTime(remaining)}</span>
          </div>
        </div>

        <div className="meter" aria-hidden="true">
          <div className="meter-fill" style={{ transform: `scaleY(${playing ? gain : 0})` }} />
        </div>
      </div>

      <div
        className="wave"
        role="slider"
        aria-label={`Seek deck ${label}`}
        aria-valuemin={0}
        aria-valuemax={Math.round(duration)}
        aria-valuenow={Math.round(time)}
        onPointerDown={seekFromPointer}
        onPointerMove={(e) => e.buttons > 0 && seekFromPointer(e)}
      >
        <div className="wave-bars">
          <WaveBars bars={bars} />
        </div>
        <div className="wave-bars done" style={{ clipPath: `inset(0 ${100 - progress * 100}% 0 0)` }}>
          <WaveBars bars={bars} />
        </div>
        {duration > 0 &&
          cues.map((c, i) =>
            c == null ? null : (
              <i key={i} className={`cue-mark c${i}`} style={{ left: `${(c / duration) * 100}%` }} />
            )
          )}
        <b className="playhead" style={{ left: `${progress * 100}%` }} />
      </div>

      <div className="deck-controls">
        <button type="button" className="btn ghost" onClick={() => onSkip(side, -1)} aria-label="Previous track">
          <PrevIcon size={18} />
        </button>
        <button
          type="button"
          className={`btn play ${playing ? "on" : ""}`}
          onClick={() => onToggle(side)}
          disabled={!track}
          aria-label={playing ? "Pause" : "Play"}
        >
          {playing ? <PauseIcon size={24} /> : <PlayIcon size={26} />}
        </button>
        <button type="button" className="btn ghost" onClick={() => onSkip(side, 1)} aria-label="Next track">
          <NextIcon size={18} />
        </button>

        <div className="hotcues" title="Hot cues: click to set / jump · right-click to clear">
          {cues.map((c, i) => (
            <button
              key={i}
              type="button"
              className={`cue c${i} ${c != null ? "set" : ""}`}
              disabled={!track}
              onClick={(e) => onCue(side, i, e.shiftKey)}
              onContextMenu={(e) => {
                e.preventDefault();
                onCue(side, i, true);
              }}
            >
              {i + 1}
            </button>
          ))}
        </div>
      </div>

      <div className="deck-sliders">
        <label className="mini-slider">
          <span>VOL</span>
          <input
            type="range"
            min={0}
            max={100}
            value={Math.round(volume * 100)}
            onChange={(e) => onVolume(side, +e.target.value / 100)}
          />
        </label>
        <div className="tempo">
          <span>TEMPO</span>
          <button type="button" onClick={() => onRate(side, -1)} aria-label="Slower">
            −
          </button>
          <button type="button" onClick={() => onRate(side, 0)} className="reset" aria-label="Reset tempo">
            1×
          </button>
          <button type="button" onClick={() => onRate(side, 1)} aria-label="Faster">
            +
          </button>
        </div>
      </div>
    </section>
  );
}

export default memo(Deck);

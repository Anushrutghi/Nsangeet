"use client";

import { memo, useContext, useMemo, useState } from "react";
import { formatTime, primaryArtist, type Track } from "../lib/catalog";
import { getEngine, useEngine, type DeckState } from "../lib/engine";
import {
  ChevronDownIcon,
  DJNavIcon,
  HeartIcon,
  NextIcon,
  PauseIcon,
  PlayIcon,
  PrevIcon,
  RepeatIcon,
  ShuffleIcon,
} from "./icons";
import Lyrics from "./Lyrics";
import type { Hue } from "../lib/useArtColor";
import { SpeedControl, Visualizer } from "./RemixControls";
import { Scene } from "./Scene";
import { ARTIST_BY_NAME } from "./screens";
import { Flood, LikesCtx, SwapArt, TrackRow, useActions } from "./ui";

type Pane = "none" | "next" | "lyrics" | "sound" | "related";

/** Seek slider that doesn't jitter while dragging. */
export function SeekBar({
  time,
  duration,
  onSeek,
  compact = false,
}: {
  time: number;
  duration: number;
  onSeek: (t: number) => void;
  compact?: boolean;
}) {
  const [drag, setDrag] = useState<number | null>(null);
  const shown = drag ?? time;
  const pct = duration > 0 ? Math.min(100, (shown / duration) * 100) : 0;
  return (
    <div
      className={`seek ${compact ? "compact" : ""}`}
      onClick={(e) => e.stopPropagation()}
    >
      <input
        type="range"
        min={0}
        max={Math.max(1, Math.round(duration * 10))}
        value={Math.round(shown * 10)}
        style={{ "--pct": `${pct}%` } as React.CSSProperties}
        onChange={(e) => setDrag(+e.target.value / 10)}
        onPointerUp={() => {
          if (drag != null) onSeek(drag);
          setDrag(null);
        }}
        onKeyUp={() => {
          if (drag != null) onSeek(drag);
          setDrag(null);
        }}
        aria-label="Seek"
      />
      {!compact && (
        <div className="seek-times">
          <span>{formatTime(shown)}</span>
          <span>{formatTime(duration)}</span>
        </div>
      )}
    </div>
  );
}

/** Seek bar that follows a deck's clock without re-rendering its parent. */
export function DeckSeek({ side, active = true, compact }: { side: 0 | 1; active?: boolean; compact?: boolean }) {
  const deck = useEngine(active).decks[side];
  return (
    <SeekBar
      time={deck.time}
      duration={deck.duration}
      onSeek={(t) => getEngine().seek(side, t)}
      compact={compact}
    />
  );
}

function DeckLyrics({ side, active, label }: { side: 0 | 1; active: boolean; label: string }) {
  const deck = useEngine(active).decks[side];
  return <Lyrics track={deck.track} time={deck.time} videoDuration={deck.duration} deckLabel={label} playing={deck.playing} rate={deck.rate} />;
}

type Props = {
  open: boolean;
  hue: Hue;
  deck: DeckState;
  deckLabel: string;
  from: string;
  shuffle: boolean;
  repeat: "off" | "one";
  automix: boolean;
  mixLen: number;
  upcoming: Track[];
  onClose: () => void;
  onToggle: () => void;
  onNext: () => void;
  onPrev: () => void;
  onShuffle: () => void;
  onRepeat: () => void;
  onAutomix: () => void;
  onOpenDJ: () => void;
  deckSide: 0 | 1;
  remixOn: boolean;
  onRemix: () => void;
};

function PlayerSheet(p: Props) {
  const { deck } = p;
  const track = deck.track;
  const [pane, setPane] = useState<Pane>("none");
  const likes = useContext(LikesCtx);
  const a = useActions();

  const related = useMemo(() => {
    if (!track) return [];
    const ar = ARTIST_BY_NAME.get(primaryArtist(track.artist));
    return (ar?.tracks ?? []).filter((t) => t.id !== track.id);
  }, [track]);

  if (!track) return null;
  const liked = likes.has(track.id);
  // Desktop always shows a side pane; lyrics by default.
  const shown: Exclude<Pane, "none"> = pane === "none" ? "lyrics" : pane;
  const togglePane = (x: Exclude<Pane, "none">) =>
    setPane((cur) => (cur === x ? "none" : x));

  return (
    <div
      className={`sheet tint ${p.open ? "open" : ""} ${pane !== "none" ? "pane-open" : ""}`}
      style={
        {
          "--h": p.hue.h,
          "--s": `${p.hue.s}%`,
          "--dir": getEngine().lastDir,
        } as React.CSSProperties
      }
      aria-hidden={!p.open}
    >
      <Flood h={p.hue.h} s={p.hue.s} />
      {p.open && <Scene track={track} className={`soft ${deck.playing ? "" : "still"}`} />}

      <header className="sheet-top">
        <button
          type="button"
          className="icon-btn"
          aria-label="Close player"
          onClick={p.onClose}
        >
          <ChevronDownIcon />
        </button>
        <div className="sheet-from swap-text" key={p.from}>
          <small>Playing from</small>
          <b>{p.from}</b>
        </div>
        <button
          type="button"
          className="icon-btn"
          aria-label="Open DJ decks"
          onClick={p.onOpenDJ}
        >
          <DJNavIcon />
        </button>
      </header>

      <div className="sheet-body">
        <div className="sheet-player">
          <div className="art-stage">
            <SwapArt
              track={track}
              record
              dir={getEngine().lastDir}
              stackClass="swap-art"
              className={deck.playing ? "playing" : ""}
            />
          </div>

          <div className="now-meta">
            <div className="now-text swap-text" key={track.id}>
              <h1 title={track.title}>{track.title}</h1>
              <button
                type="button"
                className="now-artist"
                onClick={() => a.openArtist(track.artist)}
              >
                {track.artist}
              </button>
            </div>
            <button
              type="button"
              className={`icon-btn like ${liked ? "on" : ""}`}
              aria-label={liked ? "Unlike" : "Like"}
              onClick={() => a.like(track.id)}
            >
              <HeartIcon filled={liked} size={26} />
            </button>
          </div>

          <DeckSeek side={p.deckSide} active={p.open} />

          <div className="transport">
            <button
              type="button"
              className={`icon-btn ${p.shuffle ? "on" : ""}`}
              aria-label="Shuffle"
              aria-pressed={p.shuffle}
              onClick={p.onShuffle}
            >
              <ShuffleIcon size={24} />
            </button>
            <button
              type="button"
              className="icon-btn big"
              aria-label="Previous"
              onClick={p.onPrev}
            >
              <PrevIcon size={36} />
            </button>
            <button
              type="button"
              className={`fab ${deck.playing ? "on" : ""} ${deck.buffering ? "loading" : ""}`}
              aria-label={deck.playing ? "Pause" : "Play"}
              onClick={p.onToggle}
            >
              {deck.playing ? <PauseIcon size={36} /> : <PlayIcon size={38} />}
            </button>
            <button
              type="button"
              className="icon-btn big"
              aria-label="Next"
              onClick={p.onNext}
            >
              <NextIcon size={36} />
            </button>
            <button
              type="button"
              className={`icon-btn ${p.repeat === "one" ? "on" : ""}`}
              aria-label="Repeat one"
              aria-pressed={p.repeat === "one"}
              onClick={p.onRepeat}
            >
              <RepeatIcon size={24} one={p.repeat === "one"} />
            </button>
          </div>

          <div className="sheet-extras">
            <button
              type="button"
              className={`pill tonal ${p.automix ? "on" : ""}`}
              onClick={p.onAutomix}
            >
              AutoMix{" "}
              {p.automix
                ? `· ${p.mixLen ? `${p.mixLen}s fade` : "cut"}`
                : "off"}
            </button>
            <span className="deck-tag">Deck {p.deckLabel}</span>
          </div>
        </div>

        <div className="pane">
          <div className="pane-swap" key={shown}>
            {shown === "lyrics" && (
              <DeckLyrics side={p.deckSide} active={p.open} label={p.deckLabel} />
            )}
            {shown === "next" && (
              <div className="pane-list">
                {p.upcoming.length === 0 && (
                  <div className="empty">
                    Shuffle is on — AutoMix will surprise you.
                  </div>
                )}
                {p.upcoming.map((t) => (
                  <TrackRow
                    key={t.id}
                    track={t}
                    list={p.upcoming}
                    from={p.from}
                  />
                ))}
              </div>
            )}
            {shown === "sound" && (
              <div className="pane-list sound-pane">
                <Visualizer playing={deck.playing} bars={28} />
                <p className="sound-note">
                  Songs play through YouTube, so a website can change their speed
                  but not their bass or treble.
                </p>
                <SpeedControl deck={p.deckSide} rate={deck.rate} />
                <div className="sound-row">
                  <button
                    type="button"
                    className={`pill ${p.remixOn ? "primary" : ""}`}
                    onClick={p.onRemix}
                  >
                    {p.remixOn
                      ? "■ Stop Auto Remix"
                      : "⚡ Auto Remix everything"}
                  </button>
                </div>
              </div>
            )}
            {shown === "related" && (
              <div className="pane-list">
                {related.length === 0 && (
                  <div className="empty">
                    No other songs by this artist yet.
                  </div>
                )}
                {related.map((t) => (
                  <TrackRow
                    key={t.id}
                    track={t}
                    list={related}
                    from={primaryArtist(track.artist)}
                  />
                ))}
              </div>
            )}
          </div>
        </div>
      </div>

      <nav className="sheet-tabs">
        {(
          [
            ["next", "Up next"],
            ["lyrics", "Lyrics"],
            ["sound", "Sound"],
            ["related", "Related"],
          ] as const
        ).map(([id, label]) => (
          <button
            key={id}
            type="button"
            className={`${pane === id ? "on" : ""} ${pane === "none" && id === "lyrics" ? "desk-on" : ""}`}
            onClick={() => togglePane(id)}
          >
            {label}
          </button>
        ))}
      </nav>
    </div>
  );
}

export default memo(PlayerSheet);

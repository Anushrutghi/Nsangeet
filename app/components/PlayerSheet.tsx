"use client";

import { memo, useContext, useState } from "react";
import { formatTime, type Track } from "../lib/catalog";
import { getEngine, useEngine, type DeckState, type Side } from "../lib/engine";
import {
  ChevronDownIcon,
  HeartIcon,
  NextIcon,
  PauseIcon,
  PlayIcon,
  PrevIcon,
  RepeatIcon,
  ShuffleIcon,
} from "./icons";
import Lyrics from "./Lyrics";
import { Art, LikesCtx, TrackRow, useActions } from "./ui";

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

function DeckLyrics({ side, active }: { side: Side; active: boolean }) {
  const deck = useEngine(active).decks[side];
  return <Lyrics track={deck.track} time={deck.time} videoDuration={deck.duration} playing={deck.playing} rate={deck.rate} />;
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
  repeat: "off" | "one";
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
        className={`play ${deck.buffering ? "loading" : ""}`}
        aria-label={deck.playing ? "Pause" : "Play"}
        onClick={() => engine.toggle(side)}
      >
        {deck.playing ? <PauseIcon size={large ? 34 : 24} /> : <PlayIcon size={large ? 34 : 24} />}
      </button>
      <button type="button" className="icon-btn" aria-label="Next" onClick={() => engine.next()}>
        <NextIcon size={skip} />
      </button>
      <button
        type="button"
        className={`icon-btn extra ${repeat === "one" ? "on" : ""}`}
        aria-label="Repeat one"
        aria-pressed={repeat === "one"}
        onClick={() => engine.setRepeat(repeat === "one" ? "off" : "one")}
      >
        <RepeatIcon size={20} one={repeat === "one"} />
      </button>
    </div>
  );
}

type Props = {
  open: boolean;
  deck: DeckState;
  side: Side;
  from: string;
  shuffle: boolean;
  repeat: "off" | "one";
  upcoming: Track[];
  onClose: () => void;
};

function PlayerSheet({ open, deck, side, from, shuffle, repeat, upcoming, onClose }: Props) {
  // Phones show one thing at a time; wide screens always show lyrics or the list beside the cover.
  const [pane, setPane] = useState<"none" | "next" | "lyrics">("none");
  const likes = useContext(LikesCtx);
  const a = useActions();
  const track = deck.track;
  if (!track) return null;
  const liked = likes.has(track.id);
  const shown = pane === "none" ? "lyrics" : pane;

  return (
    <div className={`sheet ${open ? "open" : ""} ${pane !== "none" ? "pane-open" : ""}`} inert={!open}>
      <header className="sheet-top">
        <button type="button" className="icon-btn" aria-label="Close player" onClick={onClose}>
          <ChevronDownIcon />
        </button>
        <span>{from}</span>
        <button
          type="button"
          className={`icon-btn ${liked ? "on" : ""}`}
          aria-label={liked ? "Unlike" : "Like"}
          aria-pressed={liked}
          onClick={() => a.like(track.id)}
        >
          <HeartIcon filled={liked} />
        </button>
      </header>

      <div className="sheet-body">
        <div className="sheet-player">
          <Art key={track.id} track={track} big className="sheet-art" />
          <div className="now-text">
            <h1>{track.title}</h1>
            <button type="button" onClick={() => a.openArtist(track.artist)}>
              {track.artist}
            </button>
          </div>
          <DeckSeek side={side} active={open} />
          <Transport deck={deck} side={side} shuffle={shuffle} repeat={repeat} large />
        </div>

        <div className="pane">
          {shown === "lyrics" ? (
            <DeckLyrics side={side} active={open} />
          ) : (
            <div className="pane-list">
              {upcoming.length === 0 && <div className="empty">Shuffle is on, so the next song is picked at random.</div>}
              {upcoming.map((t) => (
                <TrackRow key={t.id} track={t} list={upcoming} from={from} />
              ))}
            </div>
          )}
        </div>
      </div>

      <nav className="sheet-tabs" aria-label="Player">
        {(
          [
            ["next", "Up next"],
            ["lyrics", "Lyrics"],
          ] as const
        ).map(([id, label]) => (
          <button
            key={id}
            type="button"
            className={`${pane === id ? "on" : ""} ${shown === id ? "desk-on" : ""}`}
            onClick={() => setPane(pane === id ? "none" : id)}
          >
            {label}
          </button>
        ))}
      </nav>
    </div>
  );
}

export default memo(PlayerSheet);

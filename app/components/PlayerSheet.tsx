"use client";

import { memo, useContext, useState } from "react";
import { formatTime, hasArtist, thumb } from "../lib/catalog";
import { getEngine, useEngine, type DeckState, type Repeat, type Side } from "../lib/engine";
import { setSettings, type Playlist, type Settings } from "../lib/userdata";
import {
  ChevronDownIcon,
  HeartIcon,
  MoonIcon,
  NextIcon,
  PauseIcon,
  PlayIcon,
  PlusIcon,
  PrevIcon,
  QueueIcon,
  RadioIcon,
  RepeatIcon,
  ShareIcon,
  ShuffleIcon,
  VideoIcon,
  VolumeIcon,
} from "./icons";
import Lyrics from "./Lyrics";
import QueueView from "./QueueView";
import { Mosaic, allLists } from "./screens";
import { CrossfadeChoice, SleepChoice, SpeedChoice } from "./SettingsScreen";
import { AddToPlaylist, Art, Dialog, LikesCtx, share, toast, useActions } from "./ui";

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
        className={`icon-btn extra ${repeat !== "off" ? "on" : ""}`}
        aria-label={repeat === "off" ? "Repeat: off" : repeat === "all" ? "Repeat: whole list" : "Repeat: this song"}
        onClick={() => engine.setRepeat(repeat === "off" ? "all" : repeat === "all" ? "one" : "off")}
      >
        <RepeatIcon size={20} one={repeat === "one"} />
      </button>
    </div>
  );
}

type Pane = "none" | "next" | "lyrics" | "sound";
type Props = {
  open: boolean;
  deck: DeckState;
  side: Side;
  from: string;
  shuffle: boolean;
  repeat: Repeat;
  settings: Settings;
  playlists: Playlist[];
  video: boolean;
  onVideo: (on: boolean) => void;
  onClose: () => void;
};

/** The sound YouTube's player lets a website change, and where to get the rest. */
function SoundPane({ settings }: { settings: Settings }) {
  return (
    <div className="pane-list sound-pane">
      <SpeedChoice value={settings.speed} />
      <CrossfadeChoice value={settings.crossfade} />
      <div className="set-row">
        <div>
          <b>Volume</b>
        </div>
        <Volume value={settings.volume} />
      </div>
      <div className="set-row">
        <div>
          <b>Bass and equalizer</b>
          <small>These work in the WUBZ Android app. In a browser, YouTube’s player doesn’t let a website change its bass or treble.</small>
        </div>
        <a className="chip" href="/wubz.apk" download="WUBZ.apk">
          Get the app
        </a>
      </div>
    </div>
  );
}

/** Pick another playlist without leaving the player. Nothing changes until you choose how. */
function Switcher({ playlists, onClose }: { playlists: Playlist[]; onClose: () => void }) {
  const a = useActions();
  const engine = getEngine();
  const lists = allLists(playlists).filter((p) => p.tracks.length);
  return (
    <Dialog title="Switch playlist" onClose={onClose}>
      {lists.map((p) => (
        <div key={p.id} className="switch-row">
          <Mosaic tracks={p.tracks} />
          <span className="row-text">
            <span className="row-title">{p.name}</span>
            <span className="row-sub">{p.tracks.length} songs</span>
          </span>
          <button
            type="button"
            className="chip"
            onClick={() => {
              p.tracks.forEach((t) => engine.enqueue(t));
              toast(`${p.name} added to queue`);
              onClose();
            }}
          >
            Queue
          </button>
          <button
            type="button"
            className="chip on"
            onClick={() => {
              a.play(p.tracks, p.tracks[0], p.name);
              onClose();
            }}
          >
            Play now
          </button>
        </div>
      ))}
    </Dialog>
  );
}

function PlayerSheet({ open, deck, side, from, shuffle, repeat, settings, playlists, video, onVideo, onClose }: Props) {
  // Phones show one thing at a time; wide screens always show lyrics or the list beside the cover.
  const [pane, setPane] = useState<Pane>("none");
  const [box, setBox] = useState<"add" | "tune" | "switch" | null>(null);
  const likes = useContext(LikesCtx);
  const a = useActions();
  const track = deck.track;
  if (!track) return null;
  const liked = likes.has(track.id);
  const shown = pane === "none" ? "lyrics" : pane;
  const close = () => setBox(null);

  return (
    <div className={`sheet ${open ? "open" : ""} ${pane !== "none" ? "pane-open" : ""}`} inert={!open}>
      {/* eslint-disable-next-line @next/next/no-img-element */}
      <img className="ambient" src={thumb(track)} alt="" aria-hidden="true" />
      <header className="sheet-top">
        <button type="button" className="icon-btn" aria-label="Close player" onClick={onClose}>
          <ChevronDownIcon />
        </button>
        <button type="button" className="chip" onClick={() => setBox("switch")}>
          <QueueIcon size={18} /> {from}
        </button>
        <button type="button" className={`icon-btn ${video ? "on" : ""}`} aria-label="Show video" aria-pressed={video} onClick={() => onVideo(!video)}>
          <VideoIcon size={24} />
        </button>
      </header>

      <div className="sheet-body">
        <div className="sheet-player">
          {video ? <div id="video-spot" className="video-spot" /> : <Art key={track.id} track={track} big className="sheet-art" />}
          <div className="now-text">
            <div>
              <h1>{track.title}</h1>
              {hasArtist(track.artist) ? (
                <button type="button" onClick={() => a.openArtist(track.artist)}>
                  {track.artist}
                </button>
              ) : (
                <span>{track.artist}</span>
              )}
            </div>
            <button type="button" className={`icon-btn ${liked ? "on" : ""}`} aria-label={liked ? "Unlike" : "Like"} aria-pressed={liked} onClick={() => a.like(track.id)}>
              <HeartIcon filled={liked} />
            </button>
          </div>
          <DeckSeek side={side} active={open} />
          <Transport deck={deck} side={side} shuffle={shuffle} repeat={repeat} large />
          <div className="sheet-tools">
            <Volume value={settings.volume} />
            <button type="button" className="icon-btn" aria-label="Add to playlist" onClick={() => setBox("add")}>
              <PlusIcon size={24} />
            </button>
            <button type="button" className="icon-btn" aria-label="Start song radio" onClick={() => a.radio(track)}>
              <RadioIcon />
            </button>
            <button type="button" className="icon-btn" aria-label="Speed and sleep timer" onClick={() => setBox("tune")}>
              <MoonIcon />
            </button>
            <button type="button" className="icon-btn" aria-label="Share" onClick={() => void share(track.title, `https://youtu.be/${track.videoIds[0]}`)}>
              <ShareIcon />
            </button>
          </div>
        </div>

        <div className="pane">
          {shown === "lyrics" ? (
            <DeckLyrics side={side} active={open} />
          ) : shown === "sound" ? (
            <SoundPane settings={settings} />
          ) : (
            <div className="pane-list">
              <QueueView from={from} />
            </div>
          )}
        </div>
      </div>

      <nav className="sheet-tabs" aria-label="Player">
        {(
          [
            ["next", "Up next"],
            ["lyrics", "Lyrics"],
            ["sound", "Sound"],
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
      {box === "add" && <AddToPlaylist tracks={[track]} onClose={close} />}
      {box === "switch" && <Switcher playlists={playlists} onClose={close} />}
      {box === "tune" && (
        <Dialog title="Speed and sleep" onClose={close}>
          <SpeedChoice value={settings.speed} />
          <SleepChoice />
        </Dialog>
      )}
    </div>
  );
}

export default memo(PlayerSheet);

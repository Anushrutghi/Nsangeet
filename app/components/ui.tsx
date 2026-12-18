"use client";

import { createContext, memo, useContext, useEffect, useState } from "react";
import { createPortal } from "react-dom";
import { LANG_SHORT, thumb, type Track } from "../lib/catalog";
import { HeartIcon, MoreIcon, PlayIcon, PlayNextIcon, PlusIcon } from "./icons";

export type Actions = {
  play: (list: Track[], t: Track, from: string) => void;
  playNext: (t: Track) => void;
  enqueue: (t: Track) => void;
  loadDeck: (t: Track, d: 0 | 1) => void;
  like: (id: string) => void;
  openArtist: (name: string) => void;
  openPlaylist: (id: string) => void;
};

export const ActionsCtx = createContext<Actions | null>(null);
export const LikesCtx = createContext<Set<string>>(new Set());
export const NowCtx = createContext<string | null>(null);

export function useActions() {
  const a = useContext(ActionsCtx);
  if (!a) throw new Error("ActionsCtx missing");
  return a;
}

/** Square artwork cropped from a YouTube thumbnail. */
export function Art({ track, big = false, className = "" }: { track: Track; big?: boolean; className?: string }) {
  return (
    <span className={`art ${big ? "big" : ""} ${className}`}>
      {/* eslint-disable-next-line @next/next/no-img-element */}
      <img src={thumb(track, big ? "hq" : "mq")} alt="" loading="lazy" decoding="async" draggable={false} />
    </span>
  );
}

/**
 * Full-bleed colour taken from the cover. A new colour fades in over the old
 * one, so only opacity animates.
 */
export function Flood({ h, s }: { h: number; s: number }) {
  const [cur, setCur] = useState({ h, s });
  const [prev, setPrev] = useState<{ h: number; s: number } | null>(null);
  if (cur.h !== h || cur.s !== s) {
    setPrev(cur);
    setCur({ h, s });
  }
  const tint = (c: { h: number; s: number }) => ({ "--h": c.h, "--s": `${c.s}%` }) as React.CSSProperties;
  return (
    <div className="flood" aria-hidden="true">
      {prev && <i style={tint(prev)} />}
      <i key={`${cur.h}-${cur.s}`} className="in" style={tint(cur)} />
    </div>
  );
}

/** A cover as a record sleeve; the record slides out while the song plays. */
function Sleeve({ track }: { track: Track }) {
  return (
    <span className="sleeve">
      <span className="disc">
        <span className="disc-spin">
          {/* eslint-disable-next-line @next/next/no-img-element */}
          <img src={thumb(track)} alt="" draggable={false} />
        </span>
      </span>
      <Art track={track} big />
    </span>
  );
}

/**
 * Cover art that animates song changes: the old cover slides out while the
 * new one slides in (direction follows next / previous).
 */
export function SwapArt({
  track,
  big = false,
  className = "",
  stackClass = "",
  dir = 1,
  record = false,
}: {
  track: Track;
  big?: boolean;
  className?: string;
  stackClass?: string;
  dir?: 1 | -1;
  /** Show the cover as a sleeve with a record in it. */
  record?: boolean;
}) {
  const [cur, setCur] = useState(track);
  const [out, setOut] = useState<{ t: Track; dir: 1 | -1 } | null>(null);
  const [inDir, setInDir] = useState<1 | -1>(dir);
  if (track.id !== cur.id) {
    setOut({ t: cur, dir });
    setInDir(dir);
    setCur(track);
  }
  useEffect(() => {
    if (!out) return;
    const id = window.setTimeout(() => setOut(null), 650);
    return () => window.clearTimeout(id);
  }, [out]);
  return (
    <span className={`swap-stack ${stackClass}`}>
      {out && (
        <span className="swap-out" key={`o-${out.t.id}`} style={{ "--dir": out.dir } as React.CSSProperties}>
          {record ? <Sleeve track={out.t} /> : <Art track={out.t} big={big} />}
        </span>
      )}
      <span className={`swap-in ${out ? "go" : ""} ${className}`} key={cur.id} style={{ "--dir": inDir } as React.CSSProperties}>
        {record ? <Sleeve track={track} /> : <Art track={track} big={big} />}
      </span>
    </span>
  );
}

function EqBars() {
  return (
    <span className="eq" aria-label="Now playing">
      <i />
      <i />
      <i />
    </span>
  );
}

function TrackMenu({ track, onClose }: { track: Track; onClose: () => void }) {
  const a = useActions();
  const liked = useContext(LikesCtx).has(track.id);
  const run = (fn: () => void) => () => {
    fn();
    onClose();
  };
  // Render at the app root: list rows use content-visibility, which would
  // otherwise trap (clip) a fixed-position popup inside the row. The .shell
  // element carries the theme variables, so portal into it.
  const host = typeof document !== "undefined" ? document.querySelector(".shell") : null;
  if (!host) return null;
  return createPortal(
    <>
      <div className="menu-scrim" onClick={onClose} />
      <div className="menu" role="menu">
        <div className="menu-head">
          <Art track={track} />
          <div>
            <b>{track.title}</b>
            <small>{track.artist}</small>
          </div>
        </div>
        <button type="button" role="menuitem" onClick={run(() => a.playNext(track))}>
          <PlayNextIcon /> Play next
        </button>
        <button type="button" role="menuitem" onClick={run(() => a.enqueue(track))}>
          <PlusIcon size={20} /> Add to queue
        </button>
        <button type="button" role="menuitem" onClick={run(() => a.like(track.id))}>
          <HeartIcon size={20} filled={liked} /> {liked ? "Remove from liked" : "Like"}
        </button>
        <button type="button" role="menuitem" onClick={run(() => a.openArtist(track.artist))}>
          <span className="menu-ic">♪</span> Go to artist
        </button>
        <div className="menu-sep" />
        <button type="button" role="menuitem" onClick={run(() => a.loadDeck(track, 0))}>
          <span className="deck-dot a">A</span> Load on deck A
        </button>
        <button type="button" role="menuitem" onClick={run(() => a.loadDeck(track, 1))}>
          <span className="deck-dot b">B</span> Load on deck B
        </button>
      </div>
    </>,
    host
  );
}

type RowProps = {
  track: Track;
  list: Track[];
  from: string;
  index?: number;
  extra?: React.ReactNode;
};

/** List item: artwork, title, artist · language, overflow menu. */
export const TrackRow = memo(function TrackRow({ track, list, from, index, extra }: RowProps) {
  const a = useActions();
  const now = useContext(NowCtx) === track.id;
  const liked = useContext(LikesCtx).has(track.id);
  const [menu, setMenu] = useState(false);
  return (
    <div className={`row ${now ? "now" : ""}`}>
      <button type="button" className="row-main" onClick={() => a.play(list, track, from)}>
        {index != null && <span className="row-idx">{index}</span>}
        <span className="row-art">
          <Art track={track} />
          {now && <EqBars />}
        </span>
        <span className="row-text">
          <span className="row-title">{track.title}</span>
          <span className="row-sub">
            {liked && <HeartIcon size={12} filled />}
            <span className={`lang ${track.lang}`}>{LANG_SHORT[track.lang]}</span>
            {track.artist}
          </span>
        </span>
      </button>
      {extra}
      <span className="menu-anchor">
        <button type="button" className="icon-btn" aria-label="More options" onClick={() => setMenu(true)}>
          <MoreIcon size={22} />
        </button>
        {menu && <TrackMenu track={track} onClose={() => setMenu(false)} />}
      </span>
    </div>
  );
});

/** Square card for carousels. */
export const TrackCard = memo(function TrackCard({ track, list, from }: { track: Track; list: Track[]; from: string }) {
  const a = useActions();
  const now = useContext(NowCtx) === track.id;
  return (
    <button type="button" className={`card ${now ? "now" : ""}`} onClick={() => a.play(list, track, from)}>
      <span className="card-art">
        <Art track={track} big />
        {now ? (
          <EqBars />
        ) : (
          <span className="card-play" aria-hidden="true">
            <PlayIcon size={24} />
          </span>
        )}
      </span>
      <span className="card-title">{track.title}</span>
      <span className="card-sub">{track.artist}</span>
    </button>
  );
});

export function SectionHead({ title, sub, action }: { title: string; sub?: string; action?: React.ReactNode }) {
  return (
    <div className="section-head">
      <div>
        {sub && <div className="section-sub">{sub}</div>}
        <h2>{title}</h2>
      </div>
      {action}
    </div>
  );
}

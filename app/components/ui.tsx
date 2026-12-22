"use client";

import { createContext, memo, useContext, useState } from "react";
import { createPortal } from "react-dom";
import { thumb, type Track } from "../lib/catalog";
import { HeartIcon, MoreIcon, PlayIcon, PlayNextIcon, PlusIcon } from "./icons";

export type Actions = {
  play: (list: Track[], t: Track, from: string) => void;
  playNext: (t: Track) => void;
  enqueue: (t: Track) => void;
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
      <div className="menu glass" role="menu">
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

export function SectionHead({ title }: { title: string }) {
  return (
    <div className="section-head">
      <h2>{title}</h2>
    </div>
  );
}

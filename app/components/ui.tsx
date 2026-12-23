"use client";

import { createContext, memo, useContext, useEffect, useRef, useState, useSyncExternalStore } from "react";
import { createPortal } from "react-dom";
import { formatTime, hasArtist, thumb, type Track } from "../lib/catalog";
import { isFile } from "../lib/files";
import { addToPlaylist, createPlaylist, userStore } from "../lib/userdata";
import { CloseIcon, GripIcon, HeartIcon, MoreIcon, PlayIcon, PlayNextIcon, PlusIcon, QueueIcon, RadioIcon, ShareIcon, ShuffleIcon } from "./icons";

export type Actions = {
  play: (list: Track[], t: Track, from: string) => void;
  playNext: (t: Track) => void;
  enqueue: (t: Track) => void;
  like: (id: string) => void;
  /** Plays this song, then songs like it. */
  radio: (t: Track) => void;
  openArtist: (name: string) => void;
  openPlaylist: (id: string) => void;
  /** The page about the Android app. */
  openAndroid: () => void;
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

/** A small window over the app. Escape or a click outside closes it. */
export function Dialog({ title, onClose, children }: { title?: string; onClose: () => void; children: React.ReactNode }) {
  const ref = useRef<HTMLDialogElement>(null);
  useEffect(() => {
    const d = ref.current;
    d?.showModal();
    return () => d?.close();
  }, []);
  return createPortal(
    <dialog
      ref={ref}
      className="menu glass"
      aria-label={title}
      onCancel={(e) => {
        e.preventDefault();
        onClose();
      }}
      onClick={(e) => {
        e.stopPropagation();
        if (e.target === e.currentTarget) onClose();
      }}
    >
      <div className="menu-body">
        {title && <h2>{title}</h2>}
        {children}
      </div>
    </dialog>,
    document.body,
  );
}

/** A short message at the bottom of the screen. */
export function toast(text: string) {
  window.dispatchEvent(new CustomEvent("wubz-toast", { detail: text }));
}
export function Toasts() {
  const [text, setText] = useState("");
  useEffect(() => {
    let timer = 0;
    const show = (e: Event) => {
      setText((e as CustomEvent<string>).detail);
      window.clearTimeout(timer);
      timer = window.setTimeout(() => setText(""), 2600);
    };
    window.addEventListener("wubz-toast", show);
    return () => {
      window.removeEventListener("wubz-toast", show);
      window.clearTimeout(timer);
    };
  }, []);
  return (
    <div className="toast" role="status" data-on={!!text}>
      {text}
    </div>
  );
}

export async function share(title: string, url: string) {
  try {
    if (navigator.share && matchMedia("(pointer: coarse)").matches) await navigator.share({ title, url });
    else {
      await navigator.clipboard.writeText(url);
      toast("Link copied");
    }
  } catch {}
}

/** Asks for a name, for a new playlist or a rename. */
export function NameForm({ value = "", action, onDone }: { value?: string; action: string; onDone: (name: string) => void }) {
  const [name, setName] = useState(value);
  return (
    <form
      className="name-form"
      onSubmit={(e) => {
        e.preventDefault();
        if (name.trim()) onDone(name);
      }}
    >
      <input className="field" autoFocus maxLength={80} placeholder="Playlist name" aria-label="Playlist name" value={name} onChange={(e) => setName(e.target.value)} />
      <button type="submit" className="pill primary" disabled={!name.trim()}>
        {action}
      </button>
    </form>
  );
}

export function AddToPlaylist({ tracks, onClose }: { tracks: Track[]; onClose: () => void }) {
  const { playlists } = useSyncExternalStore(userStore.subscribe, userStore.get, userStore.server);
  const ids = tracks.map((t) => t.id);
  return (
    <Dialog title="Add to playlist" onClose={onClose}>
      <NameForm
        action="Create"
        onDone={(name) => {
          toast(`Added to ${createPlaylist(name, ids).name}`);
          onClose();
        }}
      />
      {playlists.map((p) => (
        <button
          key={p.id}
          type="button"
          onClick={() => {
            toast(addToPlaylist(p.id, ids) ? `Added to ${p.name}` : `Already in ${p.name}`);
            onClose();
          }}
        >
          <PlusIcon size={20} /> <span className="grow">{p.name}</span> <small>{p.trackIds.length}</small>
        </button>
      ))}
    </Dialog>
  );
}

function TrackMenu({ track, onClose }: { track: Track; onClose: () => void }) {
  const a = useActions();
  const liked = useContext(LikesCtx).has(track.id);
  const [adding, setAdding] = useState(false);
  if (adding) return <AddToPlaylist tracks={[track]} onClose={onClose} />;
  const run = (fn: () => void, say?: string) => () => {
    fn();
    if (say) toast(say);
    onClose();
  };
  return (
    <Dialog onClose={onClose}>
      <div className="menu-head">
        <Art track={track} />
        <div>
          <b>{track.title}</b>
          <small>{track.artist}</small>
        </div>
      </div>
      <button type="button" onClick={run(() => a.playNext(track), "Plays next")}>
        <PlayNextIcon /> Play next
      </button>
      <button type="button" onClick={run(() => a.enqueue(track), "Added to queue")}>
        <PlusIcon size={20} /> Add to queue
      </button>
      <button type="button" onClick={() => setAdding(true)}>
        <QueueIcon size={20} /> Add to playlist
      </button>
      <button type="button" onClick={run(() => a.radio(track))}>
        <RadioIcon /> Start song radio
      </button>
      <button type="button" onClick={run(() => a.like(track.id))}>
        <HeartIcon size={20} filled={liked} /> {liked ? "Remove from liked" : "Like"}
      </button>
      {hasArtist(track.artist) && (
        <button type="button" onClick={run(() => a.openArtist(track.artist))}>
          <span className="menu-ic">♪</span> Go to artist
        </button>
      )}
      {!isFile(track) && (
        <button type="button" onClick={run(() => void share(track.title, `https://youtu.be/${track.videoIds[0]}`))}>
          <ShareIcon /> Share
        </button>
      )}
    </Dialog>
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
            {track.id.startsWith("yt-") && <span className="badge">YouTube</span>}
            {track.artist}
          </span>
        </span>
      </button>
      {!!track.duration && <small className="row-time">{formatTime(track.duration)}</small>}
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

export function SectionHead({ title, children }: { title: string; children?: React.ReactNode }) {
  return (
    <div className="section-head">
      <h2>{title}</h2>
      {children}
    </div>
  );
}

/** Same order for the same seed, so the server and browser agree. */
export function seeded(list: Track[], seed: number) {
  const out = [...list];
  let s = seed;
  for (let i = out.length - 1; i > 0; i--) {
    s = (Math.imul(s ^ (s >>> 15), 2246822507) + 0x9e3779b9) >>> 0;
    const j = s % (i + 1);
    [out[i], out[j]] = [out[j], out[i]];
  }
  return out;
}
export const shuffled = (list: Track[]) => seeded(list, Date.now() % 100000);

/** Play and Shuffle buttons for a list. */
export function PlayRow({ tracks, from, children }: { tracks: Track[]; from: string; children?: React.ReactNode }) {
  const a = useActions();
  return (
    <div className="play-row">
      <button type="button" className="pill primary" disabled={!tracks.length} onClick={() => a.play(tracks, tracks[0], from)}>
        <PlayIcon size={20} /> Play
      </button>
      <button
        type="button"
        className="pill"
        disabled={!tracks.length}
        onClick={() => {
          const mix = shuffled(tracks);
          a.play(mix, mix[0], from);
        }}
      >
        <ShuffleIcon size={18} /> Shuffle
      </button>
      {children}
    </div>
  );
}

const ROW = 64;

/** Songs you can drag into a new order, or move with the arrow keys on the handle. */
export function SortableRows({ tracks, from, onChange }: { tracks: Track[]; from: string; onChange: (t: Track[]) => void }) {
  const [drag, setDrag] = useState<{ from: number; y: number; dy: number } | null>(null);
  const to = drag && Math.min(tracks.length - 1, Math.max(0, drag.from + Math.round(drag.dy / ROW)));
  const move = (i: number, j: number) => {
    if (i === j || j < 0 || j >= tracks.length) return;
    const next = [...tracks];
    next.splice(j, 0, ...next.splice(i, 1));
    onChange(next);
  };
  return (
    <div className="list sortable">
      {tracks.map((t, i) => {
        let y = 0;
        if (drag && to != null) {
          if (i === drag.from) y = drag.dy;
          else if (i > drag.from && i <= to) y = -ROW;
          else if (i < drag.from && i >= to) y = ROW;
        }
        return (
          <div key={t.id} className={drag?.from === i ? "held" : ""} style={y ? { transform: `translateY(${y}px)` } : undefined}>
            <TrackRow
              track={t}
              list={tracks}
              from={from}
              extra={
                <>
                  <button type="button" className="icon-btn" aria-label={`Remove ${t.title}`} onClick={() => onChange(tracks.filter((x) => x !== t))}>
                    <CloseIcon size={18} />
                  </button>
                  <button
                    type="button"
                    className="icon-btn grip"
                    aria-label={`Move ${t.title}. Use the up and down arrow keys.`}
                    onKeyDown={(e) => {
                      const by = e.key === "ArrowUp" ? -1 : e.key === "ArrowDown" ? 1 : 0;
                      if (!by) return;
                      e.preventDefault();
                      move(i, i + by);
                    }}
                    onPointerDown={(e) => {
                      e.currentTarget.setPointerCapture(e.pointerId);
                      setDrag({ from: i, y: e.clientY, dy: 0 });
                    }}
                    onPointerMove={(e) => drag && setDrag({ ...drag, dy: e.clientY - drag.y })}
                    onPointerUp={() => {
                      if (drag && to != null) move(drag.from, to);
                      setDrag(null);
                    }}
                    onPointerCancel={() => setDrag(null)}
                  >
                    <GripIcon />
                  </button>
                </>
              }
            />
          </div>
        );
      })}
    </div>
  );
}

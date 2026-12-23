import { useSyncExternalStore } from "react";
// Music files of your own. They are kept in this browser (IndexedDB) and never leave the device.
// The page plays them itself, so phones let them go on with the screen off, which
// they don't allow YouTube's player.

import { TRACK_BY_ID, type Track } from "./catalog";
import { YT_STATE, type YTPlayer } from "./youtube";
import { fileName, readId3 } from "./tags";

type Saved = { id: string; name: string; size: number; title: string; artist: string; duration: number; at: number; blob: Blob };

export const isFile = (t: Track | null | undefined) => !!t?.id.startsWith("file-");

const toTrack = (s: Saved): Track => ({ id: s.id, title: s.title, artist: s.artist, lang: "en", videoIds: [s.id], duration: s.duration, lrclibId: null, synced: false, sync: "none" });

// ---------- the store ----------

const blobs = new Map<string, Blob>();
const NONE: Track[] = [];
let tracks = NONE;
let known: Saved[] = [];
const listeners = new Set<() => void>();

function show(all: Saved[]) {
  known = all.sort((a, b) => b.at - a.at);
  blobs.clear();
  for (const s of known) blobs.set(s.id, s.blob);
  tracks = known.map(toTrack);
  for (const t of tracks) TRACK_BY_ID.set(t.id, t);
  listeners.forEach((l) => l());
}

const subscribe = (fn: () => void) => {
  listeners.add(fn);
  return () => listeners.delete(fn);
};
export const getFiles = () => tracks;
export const useFiles = () => useSyncExternalStore(subscribe, getFiles, () => NONE);
export const filesSize = () => known.reduce((sum, s) => sum + s.size, 0);

const wait = <T,>(r: IDBRequest<T>) =>
  new Promise<T>((done, fail) => {
    r.onsuccess = () => done(r.result);
    r.onerror = () => fail(r.error);
  });

async function open() {
  const r = indexedDB.open("wubz-files", 1);
  r.onupgradeneeded = () => r.result.createObjectStore("files", { keyPath: "id" });
  return wait(r);
}

async function change(work: (store: IDBObjectStore) => void) {
  const db = await open();
  try {
    await new Promise<void>((done, fail) => {
      const t = db.transaction("files", "readwrite");
      t.oncomplete = () => done();
      t.onabort = t.onerror = () => fail(t.error);
      work(t.objectStore("files"));
    });
  } finally {
    db.close();
  }
}

let loading: Promise<void> | null = null;
/** Finds the files saved here. Never fails: a browser that can't keep files just has none. */
export function loadFiles() {
  loading ??= (async () => {
    try {
      const db = await open();
      show(await wait<Saved[]>(db.transaction("files").objectStore("files").getAll()));
      db.close();
    } catch {}
  })();
  return loading;
}

/** How long a file plays, or null if this browser can't play it. */
function measure(file: Blob) {
  return new Promise<number | null>((done) => {
    const url = URL.createObjectURL(file);
    const a = new Audio();
    const end = (seconds: number | null) => {
      window.clearTimeout(timer);
      a.removeAttribute("src");
      URL.revokeObjectURL(url);
      done(seconds);
    };
    const timer = window.setTimeout(() => end(null), 10_000);
    a.preload = "metadata";
    a.onloadedmetadata = () => end(Number.isFinite(a.duration) ? Math.round(a.duration) : 0);
    a.onerror = () => end(null);
    a.src = url;
  });
}

export type Added = { added: number; again: number; refused: string[]; full: boolean };

export async function addFiles(files: File[]): Promise<Added> {
  await loadFiles();
  const result: Added = { added: 0, again: 0, refused: [], full: false };
  // Asks the browser not to clear them when space runs low.
  void navigator.storage?.persist?.().catch(() => {});
  for (const file of files) {
    if (known.some((s) => s.name === file.name && s.size === file.size)) {
      result.again++;
      continue;
    }
    const duration = await measure(file);
    if (duration == null) {
      result.refused.push(file.name);
      continue;
    }
    const tags = readId3(new Uint8Array(await file.slice(0, 512 * 1024).arrayBuffer()));
    const named = fileName(file.name);
    const saved: Saved = {
      id: `file-${crypto.randomUUID?.() ?? `${Date.now().toString(36)}${Math.random().toString(36).slice(2)}`}`,
      name: file.name,
      size: file.size,
      title: tags.title || named.title,
      artist: tags.artist || named.artist || "Your music",
      duration,
      at: Date.now(),
      blob: file,
    };
    try {
      await change((s) => s.put(saved));
    } catch {
      result.full = true;
      break;
    }
    show([saved, ...known]);
    result.added++;
  }
  return result;
}

export async function removeFile(id: string) {
  await change((s) => s.delete(id));
  TRACK_BY_ID.delete(id);
  show(known.filter((s) => s.id !== id));
}

// ---------- playing ----------

/** iPhones only change the volume with their buttons, so there one song can't fade into another. */
export const canFade = () => {
  const a = new Audio();
  a.volume = 0.5;
  return a.volume === 0.5;
};

/** Plays files with the same controls as YouTube's player, so the engine can use either. */
export class FilePlayer implements YTPlayer {
  private audio = new Audio();
  private url = "";
  private state: number = YT_STATE.UNSTARTED;

  constructor(
    private onState: (state: number) => void,
    private onError: () => void,
  ) {
    const a = this.audio;
    a.preload = "auto";
    a.setAttribute("playsinline", "");
    a.addEventListener("playing", () => this.tell(YT_STATE.PLAYING));
    a.addEventListener("waiting", () => this.tell(YT_STATE.BUFFERING));
    a.addEventListener("ended", () => this.tell(YT_STATE.ENDED));
    // A song that ends says "pause" first, and one that is replaced says it late.
    a.addEventListener("pause", () => a.paused && !a.ended && this.url && this.tell(YT_STATE.PAUSED));
    a.addEventListener("error", () => this.url && this.onError());
  }
  private tell(state: number) {
    this.state = state;
    this.onState(state);
  }

  loadVideoById({ videoId, startSeconds = 0 }: { videoId: string; startSeconds?: number }) {
    const blob = blobs.get(videoId);
    this.release();
    // Later, because the engine is still in the middle of loading.
    if (!blob) return void window.setTimeout(this.onError);
    this.url = URL.createObjectURL(blob);
    this.audio.src = this.url;
    if (startSeconds > 0) this.audio.currentTime = startSeconds;
    this.playVideo();
  }
  playVideo() {
    this.audio.play().catch((e: DOMException) => {
      // Not allowed before the first tap: wait, ready to go.
      if (e.name === "NotAllowedError") this.tell(YT_STATE.CUED);
    });
  }
  pauseVideo() {
    this.audio.pause();
  }
  stopVideo() {
    this.release();
  }
  private release() {
    const old = this.url;
    this.url = "";
    this.state = YT_STATE.UNSTARTED;
    this.audio.pause();
    if (old) URL.revokeObjectURL(old);
  }
  getCurrentTime() {
    return this.audio.currentTime;
  }
  getDuration() {
    return Number.isFinite(this.audio.duration) ? this.audio.duration : 0;
  }
  getPlayerState() {
    return this.state;
  }
  seekTo(seconds: number) {
    this.audio.currentTime = seconds;
  }
  setVolume(v: number) {
    this.audio.volume = Math.min(1, Math.max(0, v / 100));
  }
  mute() {
    this.audio.muted = true;
  }
  unMute() {
    this.audio.muted = false;
  }
  setPlaybackRate(rate: number) {
    // A new song starts at the default speed, so both.
    this.audio.defaultPlaybackRate = rate;
    this.audio.playbackRate = rate;
  }
  getAvailablePlaybackRates() {
    return [0.5, 1, 2];
  }
  destroy() {
    this.release();
  }
}

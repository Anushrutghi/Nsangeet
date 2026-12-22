// Turns a list of song names into one of your playlists. The playlist is saved at
// once and fills up as songs are found, so closing the page loses nothing: the
// import goes on the next time WUBZ is open.

import { useSyncExternalStore } from "react";
import type { SpotifyAnswer } from "../api/spotify/route";
import { CATALOG } from "./catalog";
import { matcher, spotifyLink, type Named } from "./match";
import { findOnYouTube } from "./outside";
import { createPlaylist, editPlaylist, userStore, type Playlist, type Wanted } from "./userdata";

const inCatalog = matcher(CATALOG);
const AT_ONCE = 3;
/** How long to wait before going on by itself after YouTube stopped answering. */
const LATER = 3 * 60_000;

// ---------- which imports are running ----------

type State = "running" | "stuck";
let states: Record<string, State> = {};
const listeners = new Set<() => void>();
function setState(id: string, s: State | null) {
  states = { ...states };
  if (s) states[id] = s;
  else delete states[id];
  listeners.forEach((l) => l());
}
const NONE = {};
export const useImports = () =>
  useSyncExternalStore(
    (fn) => {
      listeners.add(fn);
      return () => listeners.delete(fn);
    },
    () => states,
    () => NONE as Record<string, State>,
  );

const get = (id: string) => userStore.get().playlists.find((p) => p.id === id);
const open = (w: Wanted) => !w.id && !w.missing;

/** Records what was found for song `i`, and puts it where it belongs in the list. */
function settle(id: string, i: number, found: string | null) {
  const p = get(id);
  if (!p?.wanted?.[i]) return;
  const wanted = p.wanted.map((w, k) => (k === i ? { title: w.title, artist: w.artist, seconds: w.seconds, ...(found ? { id: found } : { missing: true }) } : w));
  const trackIds = [...p.trackIds];
  if (found && !trackIds.includes(found)) {
    // After the closest earlier song that is still in the playlist.
    let at = 0;
    for (let k = i - 1; k >= 0 && !at; k--) if (wanted[k].id) at = trackIds.indexOf(wanted[k].id!) + 1;
    trackIds.splice(at, 0, found);
  }
  editPlaylist(id, { wanted, trackIds });
}

/** Looks for every song that is still open, a few at a time. */
export async function runImport(id: string) {
  if (states[id] === "running") return;
  const todo = (get(id)?.wanted ?? []).flatMap((w, i) => (open(w) ? [i] : []));
  if (!todo.length) return;
  setState(id, "running");
  let stuck = false;
  const worker = async () => {
    for (let i = todo.shift(); i != null && !stuck; i = todo.shift()) {
      const want = get(id)?.wanted?.[i];
      if (!want) return; // the playlist was deleted
      for (let attempt = 1; ; attempt++) {
        try {
          settle(id, i, (await findOnYouTube(want))?.id ?? null);
          break;
        } catch (e) {
          if (attempt === 3 || stuck || (e as Error).message === "busy") {
            stuck = true; // YouTube can't be reached: leave the rest open
            break;
          }
          await new Promise((r) => setTimeout(r, attempt * 2000));
        }
      }
    }
  };
  await Promise.all(Array.from({ length: AT_ONCE }, worker));
  setState(id, stuck ? "stuck" : null);
  if (stuck) window.setTimeout(() => states[id] === "stuck" && void runImport(id), LATER);
}

/** Goes on with imports that were cut short. */
export const resumeImports = () => userStore.get().playlists.forEach((p) => p.wanted?.some(open) && void runImport(p.id));

/** Looks again for the songs that weren't found. */
export function retryMissing(id: string) {
  const p = get(id);
  if (p?.wanted) editPlaylist(id, { wanted: p.wanted.map((w) => (w.missing ? { ...w, missing: undefined } : w)) });
  void runImport(id);
}

export const chooseSong = (id: string, i: number, trackId: string) => settle(id, i, trackId);

/** Saves the list as a playlist, or updates the one made from the same link, and starts looking. */
export function importSongs(name: string, songs: Named[], extra: Pick<Playlist, "from" | "link">): string {
  const key = (n: Named) => `${n.title}|${n.artist}`;
  const old = extra.link ? userStore.get().playlists.find((p) => p.link === extra.link) : undefined;
  const before = new Map((old?.wanted ?? []).map((w) => [key(w), w.id]));
  const wanted: Wanted[] = songs.map((n) => {
    const id = before.get(key(n)) ?? inCatalog(n)?.id;
    return id ? { ...n, id } : { ...n };
  });
  let id = old?.id;
  if (old) {
    const was = new Set((old.wanted ?? []).map((w) => w.id));
    const has = new Set(old.trackIds);
    // Songs you took out stay out, and songs you added stay in.
    const kept = wanted.flatMap((w) => (w.id && (has.has(w.id) || !was.has(w.id)) ? [w.id] : []));
    editPlaylist(old.id, { wanted, trackIds: [...new Set([...kept, ...old.trackIds.filter((t) => !was.has(t))])] });
  } else {
    id = createPlaylist(
      name,
      wanted.flatMap((w) => (w.id ? [w.id] : [])),
      { ...extra, wanted },
    ).id;
  }
  void runImport(id!);
  return id!;
}

// ---------- Spotify links ----------

const WHY: Record<string, string> = {
  "bad-link": "That isn’t a Spotify playlist, album or song link.",
  "not-found": "Spotify can’t find this. If the playlist is private, make it public in Spotify and paste the link again.",
  empty: "This playlist has no songs.",
  unreachable: "Can’t reach Spotify right now.",
};

export type Imported = { id: string; name: string; more: boolean };
const going = new Map<string, Promise<Imported>>();

/** Reads a Spotify link into a playlist. The same link within a minute gives the same answer. */
export function importSpotify(text: string): Promise<Imported> {
  const link = spotifyLink(text);
  if (!link) return Promise.reject(new Error(WHY["bad-link"]));
  const now = going.get(link.url);
  if (now) return now;
  const job = (async () => {
    let d: SpotifyAnswer & { error?: string };
    try {
      d = await (await fetch(`/api/spotify?url=${encodeURIComponent(link.url)}`)).json();
    } catch {
      throw new Error(WHY.unreachable);
    }
    if (d.error) throw new Error(WHY[d.error] ?? WHY.unreachable);
    return { id: importSongs(d.name, d.songs, { from: "spotify", link: link.url }), name: d.name, more: d.more };
  })();
  going.set(link.url, job);
  job.then(
    () => window.setTimeout(() => going.delete(link.url), 60_000),
    () => going.delete(link.url),
  );
  return job;
}

// Turns a list of song names into one of your playlists. The playlist is saved at
// once and fills up as songs are found, so closing the page loses nothing: the
// import goes on the next time WUBZ is open.

import { useSyncExternalStore } from "react";
import type { SpotifyAnswer } from "../api/spotify/route";
import { CATALOG, TRACK_BY_ID, type Track } from "./catalog";
import { matcher, spotifyLink, type Named } from "./match";
import { findOnYouTube, type SearchError } from "./outside";
import { createPlaylist, editPlaylist, userStore, type Playlist, type Wanted } from "./userdata";

const inCatalog = matcher(CATALOG);
const AT_ONCE = 3;

// ---------- which imports are running ----------

/** "running", or when it goes on after YouTube stopped answering. */
type State = "running" | number;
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
    // A song that is in the list twice stands where it came first.
    const first = (k: number) => wanted.findIndex((w) => w.id === wanted[k].id) === k;
    for (let k = i - 1; k >= 0 && !at; k--) if (wanted[k].id && first(k)) at = trackIds.indexOf(wanted[k].id!) + 1;
    trackIds.splice(at, 0, found);
  }
  editPlaylist(id, { wanted, trackIds });
}

const same = (a: Named, b: Named) => a.title === b.title && a.artist === b.artist;

/** Finds song `i`, and with it every copy of it in the list. Returns its id, or null if YouTube doesn't have it. */
async function look(id: string, i: number): Promise<string | null> {
  const want = get(id)?.wanted?.[i];
  if (!want) return null;
  const found = want.id ?? (await findOnYouTube(want))?.id ?? null;
  get(id)?.wanted?.forEach((w, k) => open(w) && same(w, want) && settle(id, k, found));
  return found;
}

/** Looks for every song that is still open, a few at a time. */
export async function runImport(id: string) {
  if (states[id] === "running") return;
  const all = get(id)?.wanted ?? [];
  const todo = all.flatMap((w, i) => (open(w) && all.findIndex((x) => same(x, w)) === i ? [i] : []));
  if (!todo.length) return setState(id, null);
  setState(id, "running");
  let wait = 0;
  const worker = async () => {
    for (let i = todo.shift(); i != null && !wait; i = todo.shift()) {
      const want = get(id)?.wanted?.[i];
      if (!want) return; // the playlist was deleted
      if (!open(want)) continue; // tapped, and found, in the meantime
      for (let attempt = 1; ; attempt++) {
        try {
          await look(id, i);
          break;
        } catch (e) {
          const { problem, wait: seconds = 180 } = e as SearchError;
          // Asking on after a "no" only makes the break longer.
          if (attempt === 3 || wait || problem === "busy" || problem === "slow-down") {
            wait = Math.max(wait, seconds);
            break;
          }
          await new Promise((r) => setTimeout(r, attempt * 2000));
        }
      }
    }
  };
  await Promise.all(Array.from({ length: AT_ONCE }, worker));
  const until = Date.now() + wait * 1000;
  setState(id, wait ? until : null);
  if (wait) window.setTimeout(() => states[id] === until && void runImport(id), wait * 1000);
}

/** A tapped song that isn't found yet goes before all others. */
export async function findNow(id: string, i: number): Promise<Track | null> {
  const found = await look(id, i);
  return (found && TRACK_BY_ID.get(found)) || null;
}

/** The playlist's songs, with those still being looked for at their place between them. */
export function rowsOf(p: Playlist, tracks: Track[]): (Track | { want: Wanted; at: number })[] {
  const before: { want: Wanted; at: number }[] = [];
  const after = new Map<string, { want: Wanted; at: number }[]>();
  const has = new Set(tracks.map((t) => t.id));
  let last: string | null = null;
  const passed = new Set<string>();
  p.wanted?.forEach((want, at) => {
    if (want.id && has.has(want.id)) {
      // A song that is in the list twice stands where it came first.
      if (!passed.has(want.id)) last = want.id;
      passed.add(want.id);
    } else if (open(want)) {
      if (last) after.set(last, [...(after.get(last) ?? []), { want, at }]);
      else before.push({ want, at });
    }
  });
  return [...before, ...tracks.flatMap((t) => [t, ...(after.get(t.id) ?? [])])];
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
  // Songs that any playlist found before, and those this one looked for in vain, need no new search.
  const before = new Map(userStore.get().playlists.flatMap((p) => (p.wanted ?? []).flatMap((w) => (w.id ? [[key(w), w.id] as const] : []))));
  for (const w of old?.wanted ?? []) if (w.id) before.set(key(w), w.id);
  const inVain = new Set((old?.wanted ?? []).filter((w) => w.missing).map(key));
  const wanted: Wanted[] = songs.map((n) => {
    const id = before.get(key(n)) ?? inCatalog(n)?.id;
    return id ? { ...n, id } : inVain.has(key(n)) ? { ...n, missing: true } : { ...n };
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
  "slow-down": "That was a lot of links at once. Wait a minute, then try again.",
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

/** Reads the playlist's Spotify link again. Returns how many songs are new. */
export async function updateFromSpotify(p: Playlist): Promise<number> {
  const had = new Set((p.wanted ?? []).map((w) => `${w.title}|${w.artist}`));
  await importSpotify(p.link!);
  return (get(p.id)?.wanted ?? []).filter((w) => !had.has(`${w.title}|${w.artist}`)).length;
}

// Everything that is yours: likes, history, playlists and settings. Kept in
// localStorage and exposed as an external store, so the server render (empty)
// and the browser hydrate cleanly.

import { isColor, LOGO, logoInk, logoQuery, logoSvg } from "./logo";
import { TRACK_BY_ID, type Track } from "./catalog";
import { isWeak, WEAK_TEST } from "./device";
import type { Named } from "./match";

/** A song an imported playlist asks for. `id` once found; `missing` if looked for in vain. */
export type Wanted = Named & { id?: string; missing?: boolean };

export type Playlist = {
  id: string;
  name: string;
  about: string;
  trackIds: string[];
  createdAt: number;
  /** Set for imported playlists. */
  from?: "spotify" | "list";
  link?: string;
  /** The songs as they were imported, in order. */
  wanted?: Wanted[];
};

/** How one song sounds, when it isn't like the others. The Android app keeps more in here, so the rest is passed along. */
export type Sound = { speed: number; times: number; [more: string]: unknown };

export type Play = { id: string; at: number };

export type Settings = {
  name: string;
  theme: "midnight" | "black" | "white" | "auto";
  /** 2: chosen since WUBZ follows the device. Before that "midnight" was everyone's start, not a choice. */
  look: number;
  accent: "lime" | "violet" | "sky" | "mono";
  /** The logo's two colors, as #rrggbb: top left and bottom right. */
  logoFrom: string;
  logoTo: string;
  /** How see-through the bars and menus are. */
  glass: "off" | "light" | "strong";
  /** Chosen by you. Until then a weak device gets the solid look. */
  glassPicked: boolean;
  /** 1 is normal. */
  textSize: number;
  compact: boolean;
  motion: boolean;
  /** Seconds one song blends into the next; 0 is off. */
  crossfade: number;
  /** Keep playing similar songs when a list ends. */
  autoplay: boolean;
  volume: number;
  speed: number;
  history: boolean;
  shortcuts: boolean;
  /** About how long Remix stays with a song. */
  remixSeconds: number;
  dropSounds: boolean;
};

/** About how long Remix can stay with a song. */
export const REMIX_LENGTHS = [30, 45, 60, 90];

export const DEFAULTS: Settings = {
  name: "",
  theme: "auto",
  look: 2,
  accent: "lime",
  logoFrom: LOGO.from,
  logoTo: LOGO.to,
  glass: "strong",
  glassPicked: false,
  textSize: 1,
  compact: false,
  motion: true,
  crossfade: 8,
  autoplay: true,
  volume: 1,
  speed: 1,
  history: true,
  shortcuts: true,
  remixSeconds: 45,
  dropSounds: true,
};

export type UserData = {
  likes: string[];
  recents: string[];
  history: Play[];
  playlists: Playlist[];
  searches: string[];
  /** Songs that aren't in the catalog, such as YouTube videos. */
  songs: Track[];
  /** By song. */
  sounds: Record<string, Sound>;
  /** By song: seconds its lyrics were moved by hand. */
  nudges: Record<string, number>;
  settings: Settings;
};

export const USER_KEY = "nsangeet-user-v1";
const EMPTY: UserData = {
  likes: [],
  recents: [],
  history: [],
  playlists: [],
  searches: [],
  songs: [],
  sounds: {},
  nudges: {},
  settings: DEFAULTS,
};

let data: UserData = EMPTY;
let loaded = false;
const listeners = new Set<() => void>();

const strings = (v: unknown) => (Array.isArray(v) ? v.filter((x): x is string => typeof x === "string") : []);
const isTrack = (v: unknown): v is Track => {
  const t = v as Track;
  return (
    !!t &&
    typeof t.id === "string" &&
    typeof t.title === "string" &&
    typeof t.artist === "string" &&
    Array.isArray(t.videoIds) &&
    t.videoIds.length > 0 &&
    t.videoIds.every((x) => typeof x === "string" && /^[\w-]{11}$/.test(x))
  );
};

/** Keeps what is valid, so an old or damaged save can't break the app. */
function read(raw: unknown): UserData {
  const d = (raw && typeof raw === "object" ? raw : {}) as Partial<Record<keyof UserData, unknown>>;
  const list = (v: unknown) => (Array.isArray(v) ? v : []);
  const given = (d.settings ?? {}) as Record<string, unknown>;
  const settings = { ...DEFAULTS } as Record<string, unknown>;
  for (const [k, v] of Object.entries(DEFAULTS)) if (typeof given[k] === typeof v) settings[k] = given[k];
  for (const k of ["logoFrom", "logoTo"] as const) if (!isColor(settings[k])) settings[k] = DEFAULTS[k];
  if (given.look !== 2) {
    settings.look = 2;
    if (settings.theme === "midnight") settings.theme = "auto";
  }
  return {
    likes: strings(d.likes),
    recents: strings(d.recents),
    searches: strings(d.searches).slice(0, 12),
    songs: list(d.songs).filter(isTrack),
    history: list(d.history)
      .filter((p): p is Play => typeof p?.id === "string" && typeof p?.at === "number")
      .slice(0, 1000),
    playlists: list(d.playlists)
      .filter((p) => typeof p?.id === "string" && typeof p?.name === "string")
      .map((p) => ({
        id: p.id,
        name: p.name,
        about: typeof p.about === "string" ? p.about : "",
        trackIds: strings(p.trackIds),
        createdAt: Number(p.createdAt) || Date.now(),
        ...(p.from === "spotify" || p.from === "list" ? { from: p.from } : {}),
        ...(typeof p.link === "string" && p.link.startsWith("https://open.spotify.com/") ? { link: p.link } : {}),
        ...(Array.isArray(p.wanted) ? { wanted: p.wanted.filter(isWanted) } : {}),
      })),
    sounds: Object.fromEntries(
      Object.entries((d.sounds && typeof d.sounds === "object" ? d.sounds : {}) as Record<string, Partial<Sound> | null>).flatMap(([id, s]) =>
        s && typeof s === "object" ? [[id, { ...s, speed: within(s.speed, 0.5, 2), times: Math.round(within(s.times, 1, 10)) }]] : [],
      ),
    ),
    nudges: Object.fromEntries(
      Object.entries((d.nudges && typeof d.nudges === "object" ? d.nudges : {}) as Record<string, unknown>).filter(
        (n): n is [string, number] => typeof n[1] === "number" && Number.isFinite(n[1]) && n[1] !== 0 && Math.abs(n[1]) <= MOST_NUDGE,
      ),
    ),
    settings: settings as Settings,
  };
}

const MOST_NUDGE = 60;

const within = (v: unknown, min: number, max: number) => (typeof v === "number" && Number.isFinite(v) ? Math.min(max, Math.max(min, v)) : 1);

const isWanted = (w: Wanted) => typeof w?.title === "string" && typeof w?.artist === "string";

const know = (tracks: Track[]) => tracks.forEach((t) => TRACK_BY_ID.has(t.id) || TRACK_BY_ID.set(t.id, t));

function load() {
  if (loaded || typeof window === "undefined") return;
  loaded = true;
  try {
    data = read(JSON.parse(localStorage.getItem(USER_KEY) ?? "null"));
    know(data.songs);
  } catch {}
}

function commit(patch: Partial<UserData>) {
  load();
  data = { ...data, ...patch };
  try {
    localStorage.setItem(USER_KEY, JSON.stringify(data));
  } catch {}
  listeners.forEach((l) => l());
}

export const userStore = {
  subscribe(fn: () => void) {
    load();
    listeners.add(fn);
    return () => {
      listeners.delete(fn);
    };
  },
  get(): UserData {
    load();
    return data;
  },
  server(): UserData {
    return EMPTY;
  },
};

/** Remember a song from outside the catalog, so its id works everywhere. */
function keep(ids: string[]) {
  const have = new Set(data.songs.map((t) => t.id));
  const fresh = ids
    .filter((id) => id.startsWith("yt-") && !have.has(id))
    .map((id) => TRACK_BY_ID.get(id))
    .filter((t): t is Track => !!t);
  return fresh.length ? { songs: [...data.songs, ...fresh] } : {};
}

export function registerTracks(tracks: Track[]) {
  know(tracks);
}

export const tracksOf = (ids: string[]) => ids.map((id) => TRACK_BY_ID.get(id)).filter((t): t is Track => !!t);

// ---------- likes and history ----------

export function toggleLike(id: string) {
  load();
  const likes = data.likes.includes(id) ? data.likes.filter((x) => x !== id) : [id, ...data.likes];
  commit({ likes, ...keep([id]) });
}

export function pushRecent(id: string) {
  load();
  if (!data.settings.history || data.recents[0] === id) return;
  commit({
    recents: [id, ...data.recents.filter((x) => x !== id)].slice(0, 60),
    history: [{ id, at: Date.now() }, ...data.history].slice(0, 1000),
    ...keep([id]),
  });
}

export const clearHistory = () => commit({ recents: [], history: [] });

export function addSearch(q: string) {
  load();
  const s = q.trim().slice(0, 80);
  if (s.length < 2) return;
  commit({ searches: [s, ...data.searches.filter((x) => x.toLowerCase() !== s.toLowerCase())].slice(0, 12) });
}
export const clearSearches = () => commit({ searches: [] });

// ---------- settings ----------

/** Gives a song its own sound; null takes it away. */
export function setSound(id: string, patch: Partial<Sound> | null) {
  load();
  const { [id]: old, ...rest } = data.sounds;
  commit({ sounds: patch ? { ...rest, [id]: { ...(old ?? { speed: data.settings.speed, times: 1 }), ...patch } } : rest, ...keep([id]) });
}

/** Moves a song's lyrics: later if more than 0. */
export function setNudge(id: string, seconds: number) {
  load();
  const nudges = { ...data.nudges };
  const v = Math.round(Math.min(MOST_NUDGE, Math.max(-MOST_NUDGE, seconds)) * 10) / 10;
  if (v) nudges[id] = v;
  else delete nudges[id];
  commit({ nudges });
}

/** The glass that is shown: a weak device starts without it. */
export const glassOf = (s: Settings) => (!s.glassPicked && s.glass === "strong" && isWeak() ? "off" : s.glass);

export function setSettings(patch: Partial<Settings>) {
  load();
  commit({ settings: { ...data.settings, ...patch } });
  applyLook();
}

/** The icons that the browser and the phone's home screen take from the page, in the logo's colors. */
function paintIcons(from: string, to: string) {
  const own = from !== DEFAULTS.logoFrom || to !== DEFAULTS.logoTo;
  const colors = logoQuery(from, to);
  const icons = {
    icon: `data:image/svg+xml,${encodeURIComponent(logoSvg(from, to))}`,
    "apple-touch-icon": `/logo.png?${colors}&size=180&shape=full`,
    manifest: `/app.webmanifest?${colors}`,
  };
  for (const [rel, href] of Object.entries(icons))
    for (const link of document.querySelectorAll<HTMLLinkElement>(`link[rel="${rel}"]`)) {
      link.dataset.first ??= link.getAttribute("href") ?? "";
      const next = own ? href : link.dataset.first;
      if (link.getAttribute("href") !== next) link.setAttribute("href", next);
    }
}

let watching: MutationObserver | undefined;

/** Puts the look on <html>, where the CSS reads it. */
export function applyLook() {
  const { theme, accent, textSize, compact, motion, logoFrom, logoTo } = userStore.get().settings;
  const glass = glassOf(userStore.get().settings);
  Object.assign(document.documentElement.dataset, { theme, accent, glass, compact, motion });
  const { style } = document.documentElement;
  style.setProperty("--type", `${textSize}`);
  style.setProperty("--logo-from", logoFrom);
  style.setProperty("--logo-to", logoTo);
  style.setProperty("--logo-ink", logoInk(logoFrom, logoTo));
  paintIcons(logoFrom, logoTo);
  // Next.js may add the page's own icons again a moment later.
  if (watching) return;
  watching = new MutationObserver(() => {
    const { logoFrom, logoTo } = userStore.get().settings;
    paintIcons(logoFrom, logoTo);
  });
  watching.observe(document.head, { childList: true });
}

/** The same, before the first paint, so the page never flashes. */
export const LOOK_SCRIPT = `try{var s=(JSON.parse(localStorage.getItem("${USER_KEY}"))||{}).settings||{},d=document.documentElement.dataset;d.theme=!s.theme||(s.look!==2&&s.theme=="midnight")?"auto":s.theme;d.accent=s.accent||"lime";d.compact=!!s.compact;d.motion=s.motion!==false;d.glass=s.glass&&(s.glassPicked||s.glass!="strong")?s.glass:${WEAK_TEST}?"off":"strong";var y=document.documentElement.style,f=s.logoFrom||"${DEFAULTS.logoFrom}",t=s.logoTo||"${DEFAULTS.logoTo}",l=function(h){var n=parseInt(h.slice(1),16);return(n>>16)*.3+(n>>8&255)*.59+(n&255)*.11};y.setProperty("--type",+s.textSize||1);y.setProperty("--logo-from",f);y.setProperty("--logo-to",t);y.setProperty("--logo-ink",l(f)+l(t)>340?"#080b14":"#ffffff")}catch(e){}`;

// ---------- playlists ----------

export function createPlaylist(name: string, trackIds: string[] = [], extra: Pick<Playlist, "from" | "link" | "wanted"> = {}) {
  load();
  const p: Playlist = {
    id: crypto.randomUUID?.() ?? `p${Date.now().toString(36)}`,
    name: name.trim().slice(0, 80) || "New playlist",
    about: "",
    trackIds: [...new Set(trackIds)],
    createdAt: Date.now(),
    ...extra,
  };
  commit({ playlists: [p, ...data.playlists], ...keep(trackIds) });
  return p;
}

export function editPlaylist(id: string, patch: Partial<Pick<Playlist, "name" | "about" | "trackIds" | "wanted">>) {
  load();
  commit({
    playlists: data.playlists.map((p) => (p.id === id ? { ...p, ...patch } : p)),
    ...keep(patch.trackIds ?? []),
  });
}

/** Returns false if the song was already there. */
export function addToPlaylist(id: string, trackIds: string[]) {
  load();
  const p = data.playlists.find((x) => x.id === id);
  if (!p) return false;
  const fresh = trackIds.filter((t) => !p.trackIds.includes(t));
  if (fresh.length) editPlaylist(id, { trackIds: [...p.trackIds, ...fresh] });
  return fresh.length > 0;
}

export const deletePlaylist = (id: string) => {
  load();
  commit({ playlists: data.playlists.filter((p) => p.id !== id) });
};

// ---------- backup ----------

export const backup = () => JSON.stringify({ wubz: 2, ...userStore.get() });

/** Adds a backup to what is here. Throws if the text isn't one. */
export function restore(text: string) {
  const raw = JSON.parse(text) as { wubz?: number; settings?: unknown };
  if (!raw?.wubz) throw new Error("Not a WUBZ backup");
  load();
  const b = read(raw);
  know(b.songs);
  const ids = new Set(data.playlists.map((p) => p.id));
  const songs = new Map([...data.songs, ...b.songs].map((t) => [t.id, t]));
  commit({
    likes: [...new Set([...data.likes, ...b.likes])],
    recents: [...new Set([...data.recents, ...b.recents])].slice(0, 60),
    history: [...data.history, ...b.history].sort((x, y) => y.at - x.at).slice(0, 1000),
    playlists: [...data.playlists, ...b.playlists.filter((p) => !ids.has(p.id))],
    songs: [...songs.values()],
    sounds: { ...b.sounds, ...data.sounds },
    nudges: { ...b.nudges, ...data.nudges },
    // A backup of the Android app has no website settings.
    ...(raw.settings ? { settings: b.settings } : {}),
  });
  applyLook();
}

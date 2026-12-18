import raw from "../data/catalog.json";
import rawPlaylists from "../data/playlists.json";
import rawRemixes from "../data/remixes.json";

export type Lang = "ne" | "hi" | "en";

export type Track = {
  id: string;
  title: string;
  artist: string;
  lang: Lang;
  /** Primary + fallback YouTube IDs (all embeddable when resolved). */
  videoIds: string[];
  duration: number | null;
  lrclibId: number | null;
  synced: boolean;
  /** Seconds to shift lyrics by for this video (from the sync audit). */
  lyricOffset?: number;
  /** Audit result: exact = video and lyrics lengths match. */
  sync?: "exact" | "approx" | "plain" | "none";
  /** Timing was confirmed against the captions of this exact video. */
  checked?: boolean;
  /** A DJ remix upload (Remix section) rather than an original. */
  remix?: boolean;
};

export const CATALOG: Track[] = raw as Track[];

/** DJ remix uploads (Remix section). Not mixed into the main library. */
export const REMIXES: Track[] = (rawRemixes as Track[]).map((t) => ({ ...t, remix: true }));

export const TRACK_BY_ID = new Map([...CATALOG, ...REMIXES].map((t) => [t.id, t]));

export type Playlist = { id: string; name: string; owner: string; source: string; tracks: Track[] };

/** Playlists imported from Spotify, resolved to catalog tracks. */
export const PLAYLISTS: Playlist[] = (rawPlaylists as { id: string; name: string; owner: string; source: string; trackIds: string[] }[]).map(
  (p) => ({
    id: p.id,
    name: p.name,
    owner: p.owner,
    source: p.source,
    tracks: p.trackIds.map((id) => TRACK_BY_ID.get(id)).filter((t): t is Track => !!t),
  })
);

export const LANGS: { id: Lang | "all"; label: string; native: string }[] = [
  { id: "all", label: "All", native: "सबै" },
  { id: "ne", label: "Nepali", native: "नेपाली" },
  { id: "hi", label: "Hindi", native: "हिन्दी" },
  { id: "en", label: "English", native: "English" },
];

export const LANG_SHORT: Record<Lang, string> = { ne: "NE", hi: "HI", en: "EN" };

/** Main credited artist: "Sushant KC ft. Jhuma Limbu" → "Sushant KC". */
export function primaryArtist(artist: string) {
  return artist.split(/\s*(?:&|,|\bft\.?|\bfeat\.?)\s*/i)[0].trim();
}

export function thumb(track: Track, size: "mq" | "hq" = "mq") {
  return `https://i.ytimg.com/vi/${track.videoIds[0]}/${size}default.jpg`;
}

export function countBy(lang: Lang) {
  return CATALOG.filter((t) => t.lang === lang).length;
}

export function formatTime(s: number) {
  if (!Number.isFinite(s) || s < 0) s = 0;
  const m = Math.floor(s / 60);
  const sec = Math.floor(s % 60);
  return `${m}:${sec.toString().padStart(2, "0")}`;
}

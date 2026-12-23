import raw from "../data/catalog.json";
import rawPlaylists from "../data/playlists.json";
import rawRemixes from "../data/remixes.json";

export type Lang = "ne" | "hi" | "en" | "es" | "ko" | "ta";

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
  /** Views of its most played official video, December 2026. */
  views?: number;
  /** A remix upload rather than an original. */
  remix?: boolean;
};

export const CATALOG: Track[] = raw as Track[];

/** DJ remix uploads, shown on the Remix page. */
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

/** The most played songs of all time, by YouTube views. */
export const HITS: Track[] = [...CATALOG].sort((a, b) => (b.views ?? 0) - (a.views ?? 0)).slice(0, 100);
export const NEPAL_HITS: Track[] = CATALOG.filter((t) => t.lang === "ne")
  .sort((a, b) => (b.views ?? 0) - (a.views ?? 0))
  .slice(0, 30);

/** 6400000000 → "6.4B plays" */
export function plays(t: Track) {
  const v = t.views ?? 0;
  const [n, unit] = v >= 1e9 ? [v / 1e9, "B"] : v >= 1e6 ? [v / 1e6, "M"] : [v / 1e3, "K"];
  return `${n.toFixed(n < 10 && unit !== "K" ? 1 : 0)}${unit} plays`;
}

/** Main credited artist: "Sushant KC ft. Jhuma Limbu" → "Sushant KC". */
export function primaryArtist(artist: string) {
  return artist.split(/\s*(?:&|,|\bft\.?|\bfeat\.?)\s*/i)[0].trim();
}

export type ArtistInfo = { name: string; tracks: Track[] };

/** Everyone in the catalog, most songs first. */
export const ARTISTS: ArtistInfo[] = (() => {
  const map = new Map<string, Track[]>();
  for (const t of CATALOG) {
    const a = primaryArtist(t.artist);
    map.set(a, [...(map.get(a) ?? []), t]);
  }
  return [...map.entries()]
    .map(([name, tracks]) => ({ name, tracks }))
    .sort((a, b) => b.tracks.length - a.tracks.length || a.name.localeCompare(b.name));
})();
export const ARTIST_BY_NAME = new Map(ARTISTS.map((a) => [a.name, a]));
export const hasArtist = (name: string) => ARTIST_BY_NAME.has(name) || ARTIST_BY_NAME.has(primaryArtist(name));

export function thumb(track: Track, size: "mq" | "hq" = "mq") {
  if (track.id.startsWith("file-")) return "/icons/icon-512.png";
  return `https://i.ytimg.com/vi/${track.videoIds[0]}/${size}default.jpg`;
}

export function formatTime(s: number) {
  if (!Number.isFinite(s) || s < 0) s = 0;
  const m = Math.floor(s / 60);
  const sec = Math.floor(s % 60);
  return `${m}:${sec.toString().padStart(2, "0")}`;
}

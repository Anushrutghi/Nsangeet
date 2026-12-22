// Radio and recommendations from facts we have: who sings, which language, how
// popular, and which songs share a playlist. No guessing about moods.

import { CATALOG, PLAYLISTS, primaryArtist, type Track } from "./catalog";

/** Songs to follow `seed`, best match first, with a little chance so a radio is never the same twice. */
export function radio(seed: Track, n = 50): Track[] {
  const artist = primaryArtist(seed.artist).toLowerCase();
  const together = new Set(PLAYLISTS.filter((p) => p.tracks.some((t) => t.id === seed.id)).flatMap((p) => p.tracks.map((t) => t.id)));
  const size = (t: Track) => Math.log10((t.views ?? 0) + 1e5);
  return CATALOG.filter((t) => t.id !== seed.id)
    .map((t) => {
      let s = Math.random() * 2;
      if (primaryArtist(t.artist).toLowerCase() === artist) s += 2.5;
      else if (t.artist.toLowerCase().includes(artist) || seed.artist.toLowerCase().includes(primaryArtist(t.artist).toLowerCase())) s += 2;
      if (t.lang === seed.lang) s += 3;
      if (together.has(t.id)) s += 1.5;
      s -= Math.abs(size(t) - size(seed)) * 0.6;
      return [s, t] as const;
    })
    .sort((a, b) => b[0] - a[0])
    .slice(0, n)
    .map(([, t]) => t);
}

/** Songs you haven't played, by the artists and in the languages you play most. */
export function madeForYou(played: Track[], n = 30): Track[] {
  if (played.length < 3) return [];
  const count = (list: string[]) => list.reduce((m, x) => m.set(x, (m.get(x) ?? 0) + 1), new Map<string, number>());
  const artists = count(played.map((t) => primaryArtist(t.artist)));
  const langs = count(played.map((t) => t.lang));
  const heard = new Set(played.map((t) => t.id));
  return CATALOG.filter((t) => !heard.has(t.id))
    .map((t) => {
      const a = (artists.get(primaryArtist(t.artist)) ?? 0) / played.length;
      const l = (langs.get(t.lang) ?? 0) / played.length;
      return [a * 6 + l * 3 + Math.log10((t.views ?? 0) + 1) / 10, t] as const;
    })
    .sort((x, y) => y[0] - x[0])
    .slice(0, n)
    .map(([, t]) => t);
}

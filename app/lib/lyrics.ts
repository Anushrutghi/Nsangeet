// Lyrics fetching, LRC parsing and timing — used by the
// lyrics view.

import { primaryArtist, type Track } from "./catalog";
import { romanize } from "./romanize";

export type Line = { time: number; text: string };
export type LyricsData = {
  lines: Line[];
  plain: string;
  recordDuration: number | null;
};


// Parse "[mm:ss.xx]text" LRC into sorted lines (one per timestamp).
export function parseLrc(lrc: string | null | undefined): Line[] {
  if (!lrc) return [];
  const out: Line[] = [];
  const re = /\[(\d{1,2}):(\d{1,2})(?:[.:](\d{1,3}))?\]/g;
  for (const raw of lrc.split("\n")) {
    const text = raw.replace(re, "").trim();
    re.lastIndex = 0;
    let m: RegExpExecArray | null;
    while ((m = re.exec(raw)) !== null) {
      const frac = (m[3] ?? "0").padEnd(3, "0").slice(0, 3);
      out.push({
        time: +m[1] * 60 + +m[2] + +frac / 1000,
        text: text || "♪",
      });
    }
  }
  out.sort((a, b) => a.time - b.time);
  // Collapse consecutive instrumental markers.
  return out.filter((l, i) => !(l.text === "♪" && out[i - 1]?.text === "♪"));
}

// Module-level cache: each track's lyrics are fetched at most once per
// session, and the next track can be warmed before it starts.
const cache = new Map<string, Promise<LyricsData | null>>();

export function fetchLyrics(track: Track): Promise<LyricsData | null> {
  const hit = cache.get(track.id);
  if (hit) return hit;
  // The audit found nothing for these — don't fall back to a fuzzy search
  // that could return the wrong song's words.
  if (track.sync === "none" || track.remix) return Promise.resolve(null);
  const params = new URLSearchParams({
    artist: primaryArtist(track.artist),
    track: track.title,
  });
  if (track.lrclibId) params.set("id", String(track.lrclibId));
  if (track.duration) params.set("duration", String(track.duration));
  const p = fetch(`/api/lyrics?${params}`)
    .then(async (res) => {
      if (!res.ok) return null;
      const d = (await res.json()) as {
        syncedLyrics?: string | null;
        plainLyrics?: string | null;
        recordDuration?: number | null;
      };
      return {
        // Nepali and Hindi words are shown in Roman letters.
        lines: parseLrc(d.syncedLyrics).map((l) => ({ ...l, text: romanize(l.text, track.lang) })),
        plain: (d.plainLyrics ?? "").split("\n").map((l) => romanize(l, track.lang)).join("\n"),
        recordDuration: d.recordDuration ?? null,
      };
    })
    .catch(() => {
      cache.delete(track.id); // allow a retry on network failure
      return null;
    });
  cache.set(track.id, p);
  return p;
}


/**
 * How far the lyrics must shift to line up with the video, in seconds.
 * Lyrics are timed to the studio audio; music videos often add an intro.
 * Uses the real length of the playing video (known once YouTube loads it),
 * falling back to the length the catalog audit measured.
 */
export function lyricShift(track: Track, data: LyricsData | null, videoDuration: number): number {
  if (track.sync === "exact") return track.lyricOffset ?? 0;
  const video = videoDuration > 0 ? videoDuration : (track.duration ?? 0);
  const lines = data?.lines ?? [];
  if (!lines.length || video <= 0) return track.lyricOffset ?? 0;
  const end = lines[lines.length - 1].time;
  const rec = data?.recordDuration;
  if (rec && rec >= end) {
    // Video longer by a few seconds up to ~75s: that extra is an intro.
    const diff = video - rec;
    return diff > 2 && diff <= 75 ? Math.round(diff * 10) / 10 : 0;
  }
  // No record length: only shift when the video clearly runs past the words.
  const gap = video - end;
  return gap >= 30 ? Math.max(0, Math.min(180, gap - 5)) : 0;
}

// When each lyric line shows. Pure, tested in tests/timing.test.ts. The Android app does the same (Lyrics.kt).

export type Line = { time: number; text: string };

/** Lines light up this much early, in seconds: the color takes a moment to change. */
export const LEAD = 0.1;

/** The video that plays is the one that was checked if its length is this close, in seconds. */
const SAME = 3;

/** Index of the line being sung at `t` seconds, or -1 before the first. */
export function lineAt(lines: Line[], t: number): number {
  let lo = 0;
  let hi = lines.length - 1;
  let found = -1;
  while (lo <= hi) {
    const mid = (lo + hi) >> 1;
    if (lines[mid].time <= t + LEAD) {
      found = mid;
      lo = mid + 1;
    } else hi = mid - 1;
  }
  return found;
}

/** Milliseconds until line `i + 1` is due, at most half a second. */
export function untilNext(lines: Line[], i: number, t: number, rate: number): number {
  const next = lines[i + 1];
  if (!next) return 500;
  return Math.min(500, Math.max(4, ((next.time - LEAD - t) / (rate || 1)) * 1000));
}

type Timed = { sync?: string; lyricOffset?: number; duration: number | null };

/**
 * How far the lyrics must shift to line up with the video, in seconds.
 * Lyrics are timed to the studio audio; music videos often add an intro.
 * Uses the real length of the playing video (known once it loads), falling
 * back to the length the catalog audit measured.
 */
export function shiftFor(track: Timed, lines: Line[], record: number | null, playing: number): number {
  const known = track.lyricOffset ?? 0;
  const video = playing > 0 ? playing : (track.duration ?? 0);
  // Checked against one video. A backup upload of another length needs its own guess.
  const checked = !(playing > 0) || !track.duration || Math.abs(playing - track.duration) <= SAME;
  if (track.sync === "exact" && checked) return known;
  if (!lines.length || video <= 0) return known;
  const end = lines[lines.length - 1].time;
  if (record && record >= end) {
    // Video longer by a few seconds up to ~75s: that extra is an intro.
    const diff = video - record;
    return diff > 2 && diff <= 75 ? Math.round(diff * 10) / 10 : 0;
  }
  // No record length: only shift when the video clearly runs past the words.
  const gap = video - end;
  return gap >= 30 ? Math.max(0, Math.min(180, gap - 5)) : 0;
}

/**
 * Did the phone stop the song while the page was out of sight? `moved` is how far the song got in the
 * `away` seconds. Short trips don't count, and a little buffering is no stop.
 */
export const stoppedAway = (away: number, moved: number, rate = 1) => away >= 5 && moved < (away * rate) / 2;

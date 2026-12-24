// Small guards for the API routes: how often one address may ask, and answers kept
// for a while. Pure, tested in tests/limit.test.ts. Each server keeps its own.

/** Says whether an address asked more than `most` times in the last minute. */
export function limiter(most: number, now: () => number = Date.now) {
  const seen = new Map<string, number[]>();
  return (who: string) => {
    const at = now();
    if (seen.size > 5000) seen.clear();
    const times = (seen.get(who) ?? []).filter((t) => at - t < 60_000);
    if (times.length >= most) {
      seen.set(who, times);
      return true;
    }
    seen.set(who, [...times, at]);
    return false;
  };
}

export const caller = (request: Request) => request.headers.get("x-forwarded-for")?.split(",")[0].trim() || "local";

/** Keeps the last `most` answers, each for `ms`. */
export class Answers<T> {
  private kept = new Map<string, { at: number; value: T }>();
  private most: number;
  private ms: number;
  private now: () => number;
  constructor(most: number, ms: number, now: () => number = Date.now) {
    this.most = most;
    this.ms = ms;
    this.now = now;
  }
  get(key: string): T | null {
    const hit = this.kept.get(key);
    if (!hit) return null;
    if (this.now() - hit.at < this.ms) return hit.value;
    this.kept.delete(key);
    return null;
  }
  set(key: string, value: T) {
    this.kept.delete(key);
    if (this.kept.size >= this.most) this.kept.delete(this.kept.keys().next().value!);
    this.kept.set(key, { at: this.now(), value });
  }
}

/**
 * Names one lyrics answer. The record and the length asked for are part of it: the same
 * song has versions with other timing, and one request must not decide what others get.
 */
export const lyricsKey = (artist: string, track: string, id: number | null, seconds: number | null) =>
  JSON.stringify([artist, track, id, seconds && Math.round(seconds)]);

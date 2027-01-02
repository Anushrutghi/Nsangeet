// WUBZ for iPhone shows this website and plays YouTube's songs itself, so they go on behind a locked
// screen. This is the page's side of that; the app's side is ios/WUBZ/Web.swift.

import type { Track } from "./catalog";
import { YT_STATE, type YTPlayer } from "./youtube";

/** What the app says about the song it has. */
export type Report = {
  /** Counts the songs this page asked for, to tell old news from new. */
  load: number;
  song: Track | null;
  state: "loading" | "playing" | "paused" | "ended" | "failed";
  /** Is it meant to play? */
  wants: boolean;
  time: number;
  duration: number;
  rate: number;
  /** When `time` was read (Date.now() clock). */
  at: number;
  /** How often this song has finished. */
  rounds: number;
  /** Songs that began since the last report. */
  passed: string[];
  problem?: string;
};

/** For a page that is new while the app already plays. */
export type Hello = Report & { line: Track[]; past: Track[] };

/** What plays after this song, and how this one ends. */
export type Line = {
  after: string;
  songs: Track[];
  times: number;
  one: boolean;
  loop: { start: number; end: number } | null;
  sleepAt: number | null;
};

type Handler = { postMessage: (message: unknown) => Promise<unknown> };
declare global {
  interface Window {
    webkit?: { messageHandlers?: { wubz?: Handler } };
    wubzPhone?: (r: Report) => void;
  }
}

const handler = () => (typeof window === "undefined" ? undefined : window.webkit?.messageHandlers?.wubz);
/** Is this page shown by the iPhone app? */
export const inPhoneApp = () => !!handler();

/** Plays with the same controls as YouTube's player, so the engine can use either. */
export class PhonePlayer implements YTPlayer {
  private last: Report = { load: 0, song: null, state: "paused", wants: false, time: 0, duration: 0, rate: 1, at: 0, rounds: 0, passed: [] };
  private loads = 0;
  private sent = "";

  constructor(private onReport: (r: Report) => void) {
    window.wubzPhone = (r) => {
      // From before the song that was just asked for.
      if (r.load !== this.loads) return;
      this.last = r;
      this.onReport(r);
    };
  }

  private tell(what: string, more: object = {}) {
    handler()
      ?.postMessage({ do: what, ...more })
      .catch((e: unknown) => console.error("WUBZ: the app refused", what, e));
  }

  /** The song the app already has: iOS may have thrown this page away while the music went on. */
  async hello(): Promise<Hello | null> {
    try {
      const r = (await handler()?.postMessage({ do: "hello" })) as Hello | null | undefined;
      if (!r?.song) return null;
      this.loads = r.load;
      this.last = r;
      return r;
    } catch {
      return null;
    }
  }

  load(song: Track, play: boolean, at: number, rate: number, past: Track[]) {
    this.loads += 1;
    this.sent = "";
    this.last = { load: this.loads, song, state: "loading", wants: play, time: at, duration: song.duration ?? 0, rate, at: Date.now(), rounds: 0, passed: [] };
    this.tell("load", { load: this.loads, song, play, at, rate, past });
  }
  line(line: Line) {
    const text = JSON.stringify(line);
    if (text === this.sent) return;
    this.sent = text;
    this.tell("line", line);
  }
  next() {
    this.tell("next");
  }

  playVideo() {
    this.tell("play");
  }
  pauseVideo() {
    this.tell("pause");
  }
  stopVideo() {
    this.loads += 1;
    this.tell("stop", { load: this.loads });
  }
  /** Songs come with `load`, which says more than a video's id. */
  loadVideoById() {}
  getCurrentTime() {
    const { state, time, at, rate, duration } = this.last;
    if (state !== "playing") return time;
    const now = time + Math.max(0, (Date.now() - at) / 1000) * rate;
    return duration > 0 ? Math.min(duration, now) : now;
  }
  getDuration() {
    return this.last.duration;
  }
  getPlayerState() {
    return { loading: YT_STATE.BUFFERING, playing: YT_STATE.PLAYING, paused: YT_STATE.PAUSED, ended: YT_STATE.ENDED, failed: YT_STATE.UNSTARTED }[this.last.state];
  }
  seekTo(seconds: number) {
    this.last = { ...this.last, time: seconds, at: Date.now() };
    this.tell("seek", { to: seconds });
  }
  setVolume(v: number) {
    this.tell("volume", { to: v / 100 });
  }
  mute() {}
  unMute() {}
  setPlaybackRate(rate: number) {
    this.last = { ...this.last, time: this.getCurrentTime(), at: Date.now(), rate };
    this.tell("rate", { to: rate });
  }
  getAvailablePlaybackRates() {
    return [0.5, 1, 2];
  }
  destroy() {
    this.stopVideo();
  }
}

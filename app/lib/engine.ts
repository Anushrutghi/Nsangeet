import { useSyncExternalStore } from "react";
// Player engine: two YouTube "decks" so one song can fade into the next,
// plus queue and resume. Lives outside React so playback logic never depends
// on render timing; components subscribe via useSyncExternalStore.

import { ahead } from "./ahead";
import { CATALOG, HITS, TRACK_BY_ID, type Track } from "./catalog";
import { canFade, FilePlayer, getFiles, isFile } from "./files";
import { remixSegment } from "./lyrics";
import { inPhoneApp, PhonePlayer, type Hello, type Report } from "./phone";
import { followed } from "./reorder";
import { radio } from "./similar";
import { fx, unlockAudio } from "./sfx";
import { userStore } from "./userdata";
import { YT_STATE, loadYouTubeApi, type YTPlayer } from "./youtube";

export type Side = 0 | 1;

export type DeckState = {
  track: Track | null;
  playing: boolean;
  buffering: boolean;
  time: number;
  duration: number;
  rate: number;
  volume: number;
};

export type Repeat = "off" | "all" | "one";

export type EngineState = {
  ready: boolean;
  failed: boolean;
  decks: [DeckState, DeckState];
  xf: number; // 0 = full A, 1 = full B
  master: number;
  mixLen: number; // seconds
  shuffle: boolean;
  mixing: boolean;
  queue: Track[];
  needsGesture: boolean; // autoplay blocked — waiting for a tap
  repeat: Repeat;
  /** Same speed for every song: 0.5 to 2. */
  speed: number;
  /** Keep playing similar songs when a list ends. */
  autoplay: boolean;
  /** How many times this song plays before the next one, and how often it has finished. */
  times: number;
  played: number;
  /** A part that plays over and over, in seconds. Without an end it is still being picked. */
  loop: { start: number; end: number | null } | null;
  /** When the sleep timer stops the music (Date.now() clock). */
  sleepAt: number | null;
  /** The minutes that were chosen for it. */
  sleepFor: number | null;
  remix: RemixState;
  /** Why the iPhone app could not play. */
  problem: string | null;
};

export type RemixState = {
  on: boolean;
  /** Seconds of each song to play, starting at its chorus. */
  segLen: number;
  /** A riser and a boom on every drop. */
  fx: boolean;
  /** Per deck: video time where its remix segment ends. */
  ends: [number | null, number | null];
  /** Bumps on every drop, for visuals. */
  flash: number;
  count: number;
  source: string;
};

const emptyDeck = (): DeckState => ({
  track: null,
  playing: false,
  buffering: false,
  time: 0,
  duration: 0,
  rate: 1,
  volume: 1,
});

const SAVE_KEY = "nsangeet-dj-v2";
/** Auto Remix: seconds the next song plays, fading in, before its hook. */
const DROP_LEAD = 2.2;

type Saved = {
  a?: { id: string; t: number };
  b?: { id: string; t: number };
  live?: Side;
  xf?: number;
  shuffle?: boolean;
  repeat?: Repeat;
  /** The list being played. */
  context?: string[];
  queue?: string[];
  savedAt?: number;
};

export class DJEngine {
  private state: EngineState = {
    ready: false,
    failed: false,
    decks: [emptyDeck(), emptyDeck()],
    xf: 0,
    master: 1,
    mixLen: 8,
    shuffle: false,
    mixing: false,
    queue: [],
    needsGesture: false,
    repeat: "off",
    speed: 1,
    times: 1,
    played: 0,
    loop: null,
    autoplay: true,
    sleepAt: null,
    sleepFor: null,
    remix: { on: false, segLen: 45, fx: true, ends: [null, null], flash: 0, count: 0, source: "" },
    problem: null,
  };
  private listeners = new Set<() => void>();
  /** What each deck plays with now: YouTube's player, or our own for music files. */
  private players: (YTPlayer | null)[] = [null, null];
  private youtube: (YTPlayer | null)[] = [null, null];
  private files: (FilePlayer | null)[] = [null, null];
  /** In the iPhone app: plays YouTube's songs, for whichever deck is on. */
  private phone: PhonePlayer | null = null;
  private fades = true;
  private preload = [false, false];
  private intent = [false, false]; // should this deck be playing?
  private videoIdx = [0, 0];
  private spent = [false, false]; // faded out / finished — free to reuse
  private history: Track[][] = [[], []];
  private recent: string[] = [];
  private errorStreak = 0;
  private mix: { to: Side; start: number | null; dur: number; x0: number; x1: number; asked: number } | null = null;
  private context: Track[] = CATALOG;
  private ticker = 0;
  private mixTicker = 0;
  private saveTicker = 0;
  private started = false;
  private created = [false, false];
  private pending: ({ track: Track; play: boolean; at: number } | null)[] = [null, null];

  // ---------- store plumbing ----------
  subscribe = (fn: () => void) => {
    this.listeners.add(fn);
    return () => this.listeners.delete(fn);
  };
  getSnapshot = () => this.state;
  /**
   * Same state, but only replaced when something other than a deck's clock or
   * the crossfader position changes. The clock moves 4×/s (the fader 25×/s
   * during a mix), so only the few components that show it should follow it.
   */
  getSlow = () => this.slow;
  private slow: EngineState = this.state;
  private sameButClock(a: EngineState, b: EngineState) {
    for (const k of Object.keys(b) as (keyof EngineState)[])
      if (k !== "decks" && k !== "xf" && a[k] !== b[k]) return false;
    if (a.xf < 0.5 !== b.xf < 0.5) return false;
    return ([0, 1] as Side[]).every((d) => {
      const x = a.decks[d];
      const y = b.decks[d];
      return x === y || (Object.keys(y) as (keyof DeckState)[]).every((k) => k === "time" || x[k] === y[k]);
    });
  }
  private set(patch: Partial<EngineState>) {
    this.state = { ...this.state, ...patch };
    if (!this.sameButClock(this.slow, this.state)) {
      this.slow = this.state;
      this.planSoon();
    }
    this.listeners.forEach((l) => l());
  }
  private patchDeck(d: Side, patch: Partial<DeckState>) {
    const decks = [...this.state.decks] as [DeckState, DeckState];
    decks[d] = { ...decks[d], ...patch };
    this.set({ decks });
  }

  /** Deck the audience mainly hears. */
  live(): Side {
    const { decks, xf } = this.state;
    const pref: Side = xf < 0.5 ? 0 : 1;
    const other: Side = pref === 0 ? 1 : 0;
    if (!decks[pref].playing && decks[other].playing) return other;
    return pref;
  }

  gains(): [number, number] {
    const { xf, master, decks } = this.state;
    return [
      master * decks[0].volume * Math.cos((xf * Math.PI) / 2),
      master * decks[1].volume * Math.sin((xf * Math.PI) / 2),
    ];
  }

  private applyVolumes() {
    const g = this.gains();
    for (const d of [0, 1] as Side[]) {
      try {
        this.players[d]?.setVolume(Math.round(g[d] * 100));
      } catch {}
    }
  }

  // ---------- lifecycle ----------
  start(hosts: [HTMLElement, HTMLElement]) {
    if (this.started) return;
    this.started = true;
    this.fades = canFade();
    this.files = ([0, 1] as Side[]).map((d) => new FilePlayer((s) => this.onState(d, s), () => this.onError(d)));
    userStore.get(); // makes saved songs from outside the catalog known
    if (inPhoneApp()) {
      this.phone = new PhonePlayer((r) => this.onPhone(r));
      this.set({ ready: true });
      void this.phone.hello().then((on) => {
        this.restore(!on);
        if (on) this.pickUp(on);
      });
    } else this.restore();
    this.connect(hosts, 0);
    this.ticker = window.setInterval(() => this.tick(), 250);
    this.saveTicker = window.setInterval(() => this.save(), 4000);
    document.addEventListener("visibilitychange", this.onHide);
    window.addEventListener("pagehide", this.save);
  }

  /** Load the YouTube API, retrying with backoff on slow/flaky networks. */
  private connect(hosts: [HTMLElement, HTMLElement], attempt: number) {
    loadYouTubeApi().then(
      () => {
        if (this.state.failed) this.set({ failed: false });
        // Players are created once; a creation error is not a network error.
        hosts.forEach((h, i) => {
          if (this.created[i]) return;
          this.created[i] = true;
          try {
            this.createPlayer(i as Side, h);
          } catch (e) {
            console.error("WUBZ: could not create deck", i, e);
          }
        });
      },
      () => {
        if (attempt >= 1 && !this.phone) this.set({ failed: true });
        window.setTimeout(() => this.connect(hosts, attempt + 1), Math.min(30000, 3000 * (attempt + 1)));
      }
    );
  }

  private onHide = () => {
    if (document.visibilityState === "hidden") {
      this.save();
      return;
    }
    // Back in the foreground: restart anything the OS paused behind our back.
    this.resumeTries = [0, 0];
    for (const d of [0, 1] as Side[]) {
      if (this.onPhoneDeck(d)) continue; // the app knows best
      if (this.intent[d] && !this.preload[d] && !this.state.decks[d].playing) this.resume(d);
    }
  };

  // ---------- background playback ----------
  // Phones pause embedded video when the page is backgrounded. A looping
  // silent <audio> keeps the page "playing media" (timers keep running and
  // lock-screen controls stay attached), and any pause we didn't ask for is
  // undone. Started from a user gesture, as browsers require.
  private keepAlive: HTMLAudioElement | null = null;
  private resumeTries = [0, 0];

  private silentWav(seconds = 10, rate = 8000) {
    const n = seconds * rate;
    const buf = new ArrayBuffer(44 + n);
    const v = new DataView(buf);
    const str = (o: number, t: string) => [...t].forEach((c, i) => v.setUint8(o + i, c.charCodeAt(0)));
    str(0, "RIFF");
    v.setUint32(4, 36 + n, true);
    str(8, "WAVEfmt ");
    v.setUint32(16, 16, true);
    v.setUint16(20, 1, true); // PCM
    v.setUint16(22, 1, true); // mono
    v.setUint32(24, rate, true);
    v.setUint32(28, rate, true);
    v.setUint16(32, 1, true);
    v.setUint16(34, 8, true); // 8-bit
    str(36, "data");
    v.setUint32(40, n, true);
    new Uint8Array(buf, 44).fill(128); // 8-bit silence
    return URL.createObjectURL(new Blob([buf], { type: "audio/wav" }));
  }

  private armKeepAlive() {
    try {
      // A music file keeps the page going by itself, and must be what the lock screen controls.
      // So does the iPhone app.
      if (isFile(this.state.decks[this.live()].track) || this.onPhoneDeck(this.live())) return this.keepAlive?.pause();
      if (!this.keepAlive) {
        const a = new Audio(this.silentWav());
        a.loop = true;
        a.preload = "auto";
        a.setAttribute("playsinline", "");
        this.keepAlive = a;
      }
      if (this.keepAlive.paused) void this.keepAlive.play().catch(() => {});
    } catch {}
  }

  private releaseKeepAlive() {
    if (this.intent[0] || this.intent[1]) return;
    try {
      this.keepAlive?.pause();
    } catch {}
  }

  private resume(d: Side) {
    const p = this.players[d];
    if (!p) return;
    if (this.resumeTries[d] > 8) {
      // The OS won't let us — show the truth; the lock-screen ▶ or
      // reopening the app picks it back up.
      this.patchDeck(d, { playing: false, buffering: false });
      return;
    }
    this.resumeTries[d] += 1;
    try {
      p.playVideo();
    } catch {}
  }

  private createPlayer(d: Side, host: HTMLElement) {
    const first = this.pending[d];
    new window.YT!.Player(host, {
      width: 200,
      height: 113,
      // The IFrame API needs a video to build its iframe; an idle deck is
      // cued (silent, not playing) with a placeholder until it's loaded.
      videoId: first?.track.videoIds[0] ?? CATALOG[0].videoIds[0],
      playerVars: {
        autoplay: 0,
        controls: 0,
        disablekb: 1,
        fs: 0,
        rel: 0,
        playsinline: 1,
        iv_load_policy: 3,
        modestbranding: 1,
      },
      events: {
        onReady: (e) => {
          this.youtube[d] = e.target;
          if (this.youtube[0] && this.youtube[1]) this.set({ ready: true });
          if (this.standsBy(d)) return;
          this.players[d] = e.target;
          const p = this.pending[d];
          this.pending[d] = null;
          if (p) this.startVideo(d, p.track.videoIds[0], p.play, p.at);
          this.applyVolumes();
        },
        // While something else plays on this deck, YouTube's player only stands by.
        onStateChange: (e) => !this.standsBy(d) && this.onState(d, e.data),
        onError: (e: { data?: number }) => !this.standsBy(d) && this.onError(d, e?.data),
      },
    });
  }

  // ---------- the iPhone app ----------
  /** Does the iPhone app play this deck? */
  private onPhoneDeck(d: Side) {
    return !!this.phone && this.players[d] === this.phone;
  }
  /** Something other than YouTube's player has this deck. */
  private standsBy(d: Side) {
    return isFile(this.state.decks[d].track) || this.onPhoneDeck(d);
  }

  private plan: Track[] = [];
  private planTimer = 0;
  /** The last song that came from the list. */
  private anchor: string | undefined;
  private more: { seed: string; list: Track[] } | null = null;

  private planSoon() {
    if (!this.phone || this.planTimer) return;
    this.planTimer = window.setTimeout(() => this.sendPlan());
  }

  /** Tells the app what comes next: it goes on by itself while this page sleeps. */
  private sendPlan() {
    window.clearTimeout(this.planTimer);
    this.planTimer = 0;
    const d = this.live();
    const now = this.state.decks[d].track;
    if (!this.phone || !now || !this.onPhoneDeck(d)) return;
    const { queue, shuffle, repeat, autoplay, times, loop, sleepAt } = this.state;
    if (this.context.some((t) => t.id === now.id)) this.anchor = now.id;
    this.plan = ahead({
      now,
      anchor: this.anchor,
      queue,
      list: this.context,
      shuffle,
      all: repeat === "all",
      before: this.plan,
      more: (last) => {
        if (!autoplay || isFile(last)) return [];
        // Radio is a little different every time: keep the one that was planned.
        if (this.more?.seed !== last.id) this.more = { seed: last.id, list: radio(last) };
        return this.more.list;
      },
    });
    // The page plays files itself.
    const file = this.plan.findIndex(isFile);
    this.phone.line({
      after: now.id,
      songs: file < 0 ? this.plan : this.plan.slice(0, file),
      times,
      one: repeat === "one",
      loop: loop?.end != null ? { start: loop.start, end: loop.end } : null,
      sleepAt,
    });
  }

  /** The list goes on with the radio that was planned for its end. */
  private intoRadio(t: Track) {
    if (this.context.some((x) => x.id === t.id) || !this.more?.list.some((x) => x.id === t.id)) return;
    const seed = this.context.find((x) => x.id === this.more!.seed);
    this.context = seed ? [seed, ...this.more.list] : this.more.list;
  }

  private onPhone(r: Report) {
    const d = ([0, 1] as Side[]).find((x) => this.onPhoneDeck(x));
    if (d == null || !r.song) return;
    const before = this.state.decks[d].track;
    if (before?.id !== r.song.id) {
      // The app went on to another song by itself.
      const t = TRACK_BY_ID.get(r.song.id) ?? r.song;
      const past = this.history[d];
      if (past.at(-1)?.id === t.id) {
        past.pop();
        this.lastDir = -1;
      } else {
        if (before) past.push(before);
        this.lastDir = 1;
      }
      const queued = this.state.queue.some((q) => q.id === t.id);
      const begun = new Set([t.id, ...r.passed]);
      this.plan = this.plan.slice(this.plan.findIndex((p) => p.id === t.id) + 1);
      if (!queued) this.intoRadio(t);
      this.recent = [t.id, ...this.recent.filter((id) => id !== t.id)].slice(0, 40);
      this.set({ queue: this.state.queue.filter((q) => !begun.has(q.id)), played: 0, loop: null });
      this.patchDeck(d, { track: t });
    }
    if (r.state === "ended") {
      this.onState(d, YT_STATE.ENDED);
      return;
    }
    this.spent[d] = false;
    this.intent[d] = r.wants;
    this.patchDeck(d, { playing: r.state === "playing", buffering: r.state === "loading" && r.wants, time: this.phone!.getCurrentTime(), duration: r.duration || this.state.decks[d].duration });
    const problem = r.state === "failed" ? (r.problem ?? "This song could not be played.") : null;
    if (problem !== this.state.problem) this.set({ problem });
    if (r.rounds !== this.state.played) this.set({ played: r.rounds });
    if (r.state === "playing") this.set({ needsGesture: false });
  }

  /** This page is new, but the app was already playing. */
  private pickUp(r: Hello) {
    const d = this.live();
    const known = (list: Track[]) => list.map((t) => TRACK_BY_ID.get(t.id) ?? t);
    const queued = new Set(this.state.queue.map((t) => t.id));
    this.history[d] = known(r.past);
    this.plan = known(r.line).filter((t) => !queued.has(t.id));
    // Search results are not kept between visits, but the app still has them.
    const rest = [...known([r.song!]), ...this.plan];
    const have = new Set(this.context.map((t) => t.id));
    if (!rest.every((t) => have.has(t.id))) this.context = rest;
    this.players[d] = this.phone;
    this.patchDeck(d, { track: TRACK_BY_ID.get(r.song!.id) ?? r.song });
    this.onPhone(r);
    this.planSoon();
  }

  // ---------- deck operations ----------
  /** Where each deck's song was asked to start, until it has. */
  private startAt = [0, 0];

  /** A slow start can lose the start position: put it back. */
  private holdStart(d: Side) {
    const at = this.startAt[d];
    this.startAt[d] = 0;
    try {
      const p = this.players[d];
      if (p && at > 0 && p.getCurrentTime() < at - 3) p.seekTo(at, true);
    } catch {}
  }

  private startVideo(d: Side, videoId: string, play: boolean, at = 0) {
    const p = this.players[d];
    this.intent[d] = play;
    if (!p) return;
    const track = this.state.decks[d].track;
    if (p === this.phone && track) {
      this.preload[d] = false;
      this.startAt[d] = 0;
      if (!play) this.patchDeck(d, { buffering: false });
      this.phone.load(track, play, at, this.state.decks[d].rate, this.history[d].filter((t) => !isFile(t)).slice(-20));
      this.applyVolumes();
      this.planSoon();
      return;
    }
    this.preload[d] = !play;
    this.startAt[d] = at;
    try {
      if (!play) p.mute();
      else p.unMute();
      p.loadVideoById({ videoId, startSeconds: at });
    } catch {}
    this.applyVolumes();
  }

  load(d: Side, track: Track, opts: { play?: boolean; at?: number; keepHistory?: boolean } = {}) {
    const play = !!opts.play;
    const prev = this.state.decks[d].track;
    if (prev && !opts.keepHistory && prev.id !== track.id) {
      this.history[d].push(prev);
      if (this.history[d].length > 50) this.history[d].shift();
    }
    this.spent[d] = false;
    this.videoIdx[d] = 0;
    this.recent = [track.id, ...this.recent.filter((id) => id !== track.id)].slice(0, 40);
    this.patchDeck(d, {
      track,
      time: opts.at ?? 0,
      duration: track.duration ?? 0,
      playing: false,
      buffering: true,
    });
    this.usePlayer(d, track);
    if (!this.players[d]) {
      this.pending[d] = { track, play, at: opts.at ?? 0 };
      this.intent[d] = play;
      return;
    }
    this.startVideo(d, track.videoIds[0], play, opts.at ?? 0);
  }

  /** Gives the deck the player this song needs, and quiets the other one. */
  private usePlayer(d: Side, track: Track) {
    // Remixes need two players at once, so there the app uses YouTube's too.
    const phone = !isFile(track) && !this.state.remix.on ? this.phone : null;
    const next = isFile(track) ? this.files[d] : (phone ?? this.youtube[d]);
    if (next === this.players[d]) return;
    try {
      if (this.onPhoneDeck(d)) this.phone!.stopVideo();
      else if (isFile(track) || phone) this.youtube[d]?.pauseVideo();
      else this.files[d]?.stopVideo();
    } catch {}
    if (isFile(track) || phone) this.pending[d] = null;
    if (phone) {
      this.files[d]?.stopVideo();
      // There is one app player: the other deck gives it up.
      const other: Side = d === 0 ? 1 : 0;
      if (this.onPhoneDeck(other)) this.players[other] = this.youtube[other];
    }
    this.players[d] = next;
    try {
      next?.setPlaybackRate(this.state.decks[d].rate);
    } catch {}
  }

  play(d: Side) {
    const p = this.players[d];
    const deck = this.state.decks[d];
    if (!deck.track) return;
    this.intent[d] = true;
    this.preload[d] = false;
    this.spent[d] = false;
    this.resumeTries[d] = 0;
    this.armKeepAlive();
    this.set({ needsGesture: false });
    // Nobody else is playing and the crossfader hides this deck → bring
    // it forward so pressing play is always audible.
    const other: Side = d === 0 ? 1 : 0;
    if (!this.state.decks[other].playing && !this.mix) {
      const xf = d === 0 ? 0 : 1;
      if (Math.abs(this.state.xf - xf) > 0.5) this.setXf(xf);
    }
    if (!p) {
      if (this.pending[d]) this.pending[d]!.play = true;
      return;
    }
    try {
      p.unMute();
      p.playVideo();
    } catch {}
    this.applyVolumes();
  }

  pause(d: Side) {
    this.intent[d] = false;
    try {
      this.players[d]?.pauseVideo();
    } catch {}
    this.patchDeck(d, { playing: false });
    this.releaseKeepAlive();
  }

  /** Does either deck mean to be playing? */
  wantsPlay() {
    return this.intent[0] || this.intent[1];
  }

  toggle(d: Side) {
    if (this.state.decks[d].playing) this.pause(d);
    else this.play(d);
  }

  seek(d: Side, t: number) {
    try {
      this.players[d]?.seekTo(t, true);
    } catch {}
    this.patchDeck(d, { time: t });
  }

  setXf(x: number) {
    this.set({ xf: Math.min(1, Math.max(0, x)) });
    this.applyVolumes();
  }

  setShuffle(on: boolean) {
    this.set({ shuffle: on });
  }
  setContext(list: Track[]) {
    this.context = list.length ? list : CATALOG;
    this.plan = [];
    this.planSoon();
  }

  setRepeat(r: Repeat) {
    this.set({ repeat: r });
  }
  setCrossfade(seconds: number) {
    this.set({ mixLen: seconds });
  }
  setAutoplay(on: boolean) {
    this.set({ autoplay: on });
  }
  setVolume(v: number) {
    this.set({ master: Math.min(1, Math.max(0, v)) });
    this.applyVolumes();
  }
  setSpeed(rate: number) {
    this.set({ speed: rate });
    for (const d of [0, 1] as Side[]) {
      this.patchDeck(d, { rate });
      try {
        this.players[d]?.setPlaybackRate(rate);
      } catch {}
    }
  }
  /** Another song is on: it starts its rounds from the beginning. */
  newSong(times: number) {
    this.set({ times, played: 0, loop: null });
  }
  setTimes(times: number) {
    this.set({ times });
  }
  setLoop(loop: EngineState["loop"]) {
    this.set({ loop });
  }
  /** One more round of the song, if it has any left. */
  private again(d: Side) {
    const { played, times, remix } = this.state;
    if (remix.on || played + 1 >= times) return false;
    this.set({ played: played + 1 });
    this.seek(d, 0);
    return true;
  }
  setSleep(minutes: number | null) {
    this.set({ sleepAt: minutes ? Date.now() + minutes * 60_000 : null, sleepFor: minutes });
  }
  /** A new order for the queue. */
  setQueue(queue: Track[]) {
    this.set({ queue });
  }
  /** The list that plays was changed: what comes next follows it, and the song that is on goes on. */
  follow(before: Track[], after: Track[]) {
    const next = followed(this.context, before, after, this.state.decks[this.live()].track?.id);
    if (!next?.length) return;
    this.context = next;
    this.set({});
  }
  /** Pauses everything. */
  halt() {
    if (this.mix) this.finishMix(false);
    for (const d of [0, 1] as Side[]) this.pause(d);
  }

  /** Play a track from a list: the list becomes what AutoMix continues through. */
  playFrom(list: Track[], t: Track) {
    this.setContext(list);
    this.playNow(t);
  }

  // ---------- Auto Remix ----------
  // Plays the hook of every song back to back: each track starts at its
  // chorus (found from the synced lyrics) and plays about segLen seconds. The
  // next one fades in under it and lands on the first word of its own hook.
  private remixList: Track[] = [];
  private remixIdx = 0;
  private remixPreparing = false;
  /** Per deck: video time where its hook is sung. */
  private hooks = [0, 0];
  private dropTimer = 0;
  private dropPending = false;

  private patchRemix(p: Partial<RemixState>) {
    this.set({ remix: { ...this.state.remix, ...p } });
  }

  setRemixOptions(p: Partial<Pick<RemixState, "segLen" | "fx">>) {
    this.patchRemix(p);
  }

  async startRemix(list: Track[], source: string) {
    if (!list.length) return;
    unlockAudio(); // called from the button tap
    const shuffled = [...list];
    for (let i = shuffled.length - 1; i > 0; i--) {
      const j = Math.floor(Math.random() * (i + 1));
      [shuffled[i], shuffled[j]] = [shuffled[j], shuffled[i]];
    }
    this.remixList = shuffled;
    this.remixIdx = 0;
    this.cancelDrop();
    if (this.mix) this.finishMix(true);
    this.patchRemix({ on: true, count: 1, source, ends: [null, null], flash: Date.now() });
    const live = this.live();
    const other: Side = live === 0 ? 1 : 0;
    const t = shuffled[0];
    const { hook, end } = await remixSegment(t, this.state.remix.segLen);
    if (!this.state.remix.on || this.remixList !== shuffled) return;
    if (this.state.decks[other].playing) this.pause(other);
    this.load(live, t, { play: true, at: Math.max(0, hook - 1) });
    this.setXf(live === 0 ? 0 : 1);
    this.setRemixEnd(live, end);
    if (this.state.remix.fx) fx("boom");
    void this.prepareRemix();
  }

  stopRemix() {
    if (!this.state.remix.on) return;
    this.cancelDrop();
    this.patchRemix({ on: false, ends: [null, null] });
    // Prepared for the remix, and the app goes on from here.
    if (this.phone) this.spent[this.live() === 0 ? 1 : 0] = true;
  }

  private cancelDrop() {
    window.clearTimeout(this.dropTimer);
    this.dropPending = false;
  }

  private setRemixEnd(d: Side, v: number | null) {
    const ends = [...this.state.remix.ends] as [number | null, number | null];
    ends[d] = v;
    this.patchRemix({ ends });
  }

  /** Cue the next song's chorus on the idle deck, silently. */
  private async prepareRemix(deck?: Side, play = false) {
    if (this.remixPreparing || !this.remixList.length) return;
    this.remixPreparing = true;
    try {
      const other: Side = deck ?? (this.live() === 0 ? 1 : 0);
      this.remixIdx = (this.remixIdx + 1) % this.remixList.length;
      const t = this.remixList[this.remixIdx];
      const { hook, end } = await remixSegment(t, this.state.remix.segLen);
      if (!this.state.remix.on) return;
      this.hooks[other] = hook;
      this.load(other, t, { play, at: Math.max(0, hook - DROP_LEAD) });
      this.setRemixEnd(other, end);
    } finally {
      this.remixPreparing = false;
    }
  }

  /**
   * Bring `to` in so its hook lands on the drop. It starts a moment before the
   * hook; from then on everything (fade, riser, boom, visuals) is timed from
   * that video's own clock, so a slow start can't push the drop off.
   */
  private remixDrop(to: Side) {
    if (this.dropPending) return;
    this.dropPending = true;
    const asked = performance.now();
    const withFx = this.state.remix.fx;
    let rising = false;
    this.mixTo(to, DROP_LEAD);
    const land = () => {
      this.dropPending = false;
      if (this.state.remix.on) this.patchRemix({ count: this.state.remix.count + 1, flash: Date.now() });
    };
    const watch = () => {
      if (!this.state.remix.on) return;
      const left = this.untilHook(to);
      if (!this.state.decks[to].playing || left == null) {
        if (performance.now() - asked > 8000) land();
        else this.dropTimer = window.setTimeout(watch, 40);
        return;
      }
      if (!rising) {
        rising = true;
        if (withFx && left > 0.8) fx("riser", { duration: left - 0.05 });
      }
      if (left > 0.3) {
        this.dropTimer = window.setTimeout(watch, 40);
        return;
      }
      if (withFx) fx("boom", { delay: Math.max(0, left) });
      this.dropTimer = window.setTimeout(land, Math.max(0, left * 1000));
    };
    watch();
  }

  /** Seconds until the hook of the song on deck `d` is sung. */
  private untilHook(d: Side): number | null {
    try {
      const t = this.players[d]?.getCurrentTime();
      return t == null ? null : (this.hooks[d] - t) / (this.state.decks[d].rate || 1);
    } catch {
      return null;
    }
  }

  private remixTick(live: Side, L: DeckState) {
    const end = this.state.remix.ends[live];
    if (end == null) return;
    const other: Side = live === 0 ? 1 : 0;
    const O = this.state.decks[other];
    const ready = !!O.track && !this.spent[other];
    const left = (end - L.time) / (L.rate || 1);
    if (!ready) {
      if (left < 20) void this.prepareRemix();
      return;
    }
    // Start early enough for the new hook to land as this line ends.
    if (left <= DROP_LEAD + 0.3) this.remixDrop(other);
  }

  /** Player "next": a quick blend into the next track. */
  next() {
    this.lastDir = 1;
    if (this.state.remix.on) {
      const other: Side = this.live() === 0 ? 1 : 0;
      if (this.state.decks[other].track && !this.spent[other]) {
        this.remixDrop(other);
        return;
      }
      return; // next remix song still cueing — it drops in a moment
    }
    // Like tapping a song: switch instantly on the playing deck (a blend to
    // the idle deck lagged, and on phones could fail to start at all).
    const live = this.live();
    if (this.onPhoneDeck(live)) {
      this.sendPlan();
      const t = this.plan[0];
      if (!t) return this.halt();
      // The app may have it ready already.
      if (!isFile(t)) return this.phone!.next();
      this.dequeue(t.id);
      return this.playNow(t);
    }
    const other: Side = live === 0 ? 1 : 0;
    const o = this.state.decks[other];
    const up = this.state.queue[0];
    const t = o.track && !this.spent[other] && (!up || o.track.id === up.id) ? o.track : this.pickNext(this.state.decks[live].track);
    if (!t) return this.halt();
    if (up && t.id === up.id) this.dequeue(up.id);
    this.playNow(t);
  }

  /** Direction of the last song change (+1 next, -1 previous), for UI animation. */
  lastDir: 1 | -1 = 1;

  prev() {
    this.lastDir = -1;
    this.skip(this.live(), -1);
  }

  /** Preview of what plays next (doesn't consume the queue). */
  upcoming(n = 12): Track[] {
    const { decks, queue, shuffle } = this.state;
    const live = this.live();
    if (this.onPhoneDeck(live) && this.plan.length) {
      const waiting = new Set(queue.map((t) => t.id));
      return [...queue, ...this.plan.filter((t) => !waiting.has(t.id))].filter((t, i, all) => t.id !== decks[live].track?.id && all.findIndex((x) => x.id === t.id) === i).slice(0, n);
    }
    const other: Side = live === 0 ? 1 : 0;
    const out: Track[] = [];
    const seen = new Set<string>();
    const add = (t: Track | null | undefined) => {
      if (t && !seen.has(t.id) && t.id !== decks[live].track?.id) {
        seen.add(t.id);
        out.push(t);
      }
    };
    const o = decks[other];
    if (o.track && !this.spent[other] && !o.playing) add(o.track);
    queue.forEach(add);
    if (!shuffle) {
      const list = this.context;
      const cur = decks[live].track;
      const idx = cur ? list.findIndex((t) => t.id === cur.id) : -1;
      const loops = this.state.repeat === "all" || idx < 0;
      for (let k = 1; k < list.length && out.length < n && (loops || idx + k < list.length); k++) add(list[(idx + k) % list.length]);
    }
    return out.slice(0, n);
  }

  // ---------- queue ----------
  enqueueNext(t: Track) {
    this.set({ queue: [t, ...this.state.queue.filter((q) => q.id !== t.id)] });
  }

  enqueue(t: Track) {
    if (this.state.queue.some((q) => q.id === t.id)) return;
    this.set({ queue: [...this.state.queue, t] });
  }
  dequeue(id: string) {
    this.set({ queue: this.state.queue.filter((q) => q.id !== id) });
  }
  clearQueue() {
    this.set({ queue: [] });
  }

  private pickNext(from: Track | null): Track | null {
    const onDecks = new Set(this.state.decks.map((d) => d.track?.id));
    if (this.state.queue.length) {
      const [head, ...rest] = this.state.queue;
      this.set({ queue: rest });
      return head;
    }
    const list = this.context.length ? this.context : CATALOG;
    if (this.state.shuffle) {
      const fresh = list.filter((t) => !onDecks.has(t.id) && !this.recent.includes(t.id));
      const pool = fresh.length ? fresh : list.filter((t) => !onDecks.has(t.id));
      const pick = pool.length ? pool : list;
      return pick[Math.floor(Math.random() * pick.length)];
    }
    const idx = from ? list.findIndex((t) => t.id === from.id) : -1;
    // Going forward past the end of the list: more like it, or stop.
    if (idx === list.length - 1 && from && this.state.repeat !== "all" && this.lastDir > 0) {
      if (!this.state.autoplay) return null;
      // After files come more files: YouTube couldn't start behind a locked screen.
      this.context = isFile(from) ? [from, ...getFiles().filter((t) => t.id !== from.id)] : [from, ...radio(from)];
      if (this.context.length === 1) return null;
      return this.context[1] ?? null;
    }
    for (let k = 1; k <= list.length; k++) {
      const t = list[(idx + k + list.length) % list.length];
      if (!onDecks.has(t.id)) return t;
    }
    return list[0];
  }

  /** Previous/next on a deck. */
  skip(d: Side, dir: -1 | 1) {
    const deck = this.state.decks[d];
    const wasPlaying = deck.playing || this.intent[d];
    if (dir === -1) {
      if (deck.time > 5) return this.seek(d, 0);
      const prev = this.history[d].pop();
      if (prev) this.load(d, prev, { play: wasPlaying, keepHistory: true });
      return;
    }
    const t = this.pickNext(deck.track);
    if (t) this.load(d, t, { play: wasPlaying });
  }

  /** Library "play": mix the track in on the idle deck (or start it). */
  playNow(t: Track) {
    this.lastDir = 1;
    this.stopRemix();
    // A tapped song switches *instantly* on the deck that is already
    // playing. Crossfading to the idle deck made the old song keep showing
    // (and playing) for several seconds while the other player buffered —
    // and on phones that second player may not be allowed to start at all,
    // so the radio filled the gap with a different song.
    if (this.mix) this.finishMix(false);
    const live = this.live();
    const other: Side = live === 0 ? 1 : 0;
    if (this.state.decks[other].playing || this.intent[other]) {
      this.intent[other] = false;
      try {
        this.players[other]?.pauseVideo();
      } catch {}
      this.patchDeck(other, { playing: false });
    }
    // Whatever the idle deck had preloaded was picked for the old song.
    this.spent[other] = true;
    this.load(live, t, { play: true });
    this.setXf(live === 0 ? 0 : 1);
    this.armKeepAlive();
    this.set({ needsGesture: false });
  }

  // ---------- mixing ----------
  mixTo(to: Side, seconds: number) {
    if (this.mix) this.finishMix(true);
    const from: Side = to === 0 ? 1 : 0;
    const deck = this.state.decks[to];
    if (!deck.track || this.spent[to]) {
      const t = this.pickNext(this.state.decks[from].track);
      if (!t) return;
      this.load(to, t, { play: true });
    } else if (!deck.playing) {
      this.intent[to] = true;
      this.preload[to] = false;
      try {
        this.players[to]?.unMute();
        this.players[to]?.playVideo();
      } catch {}
    }
    const x1 = to === 0 ? 0 : 1;
    if (seconds <= 0.05) {
      this.setXf(x1);
      this.endMix(to);
      return;
    }
    this.mix = { to, start: null, dur: seconds * 1000, x0: this.state.xf, x1, asked: performance.now() };
    this.set({ mixing: true });
    // Only runs during a blend.
    window.clearInterval(this.mixTicker);
    this.mixTicker = window.setInterval(() => this.mixStep(), 40);
  }

  private mixStep() {
    const m = this.mix;
    if (!m) return window.clearInterval(this.mixTicker);
    const now = performance.now();
    if (m.start == null) {
      // Wait for the incoming deck to actually make sound (max 6s).
      if (this.state.decks[m.to].playing || now - m.asked > 6000) m.start = now;
      else return;
      // Remix: be fully in exactly when the hook is sung.
      const left = this.dropPending ? this.untilHook(m.to) : null;
      if (left != null) m.dur = Math.max(250, Math.min(4000, left * 1000));
    }
    const k = Math.min(1, (now - m.start) / m.dur);
    const ease = k * k * (3 - 2 * k);
    this.setXf(m.x0 + (m.x1 - m.x0) * ease);
    if (k >= 1) this.finishMix(true);
  }

  private finishMix(complete: boolean) {
    const m = this.mix;
    this.mix = null;
    this.set({ mixing: false });
    if (!m) return;
    if (complete) {
      this.setXf(m.x1);
      this.endMix(m.to);
    }
  }

  private endMix(to: Side) {
    const from: Side = to === 0 ? 1 : 0;
    if (this.state.decks[from].playing || this.intent[from]) this.pause(from);
    this.spent[from] = true;
    if (this.state.remix.on) {
      this.setRemixEnd(from, null);
      window.setTimeout(() => void this.prepareRemix(), 400);
    }
  }

  // ---------- events ----------
  private onState(d: Side, s: number) {
    const p = this.players[d];
    if (s === YT_STATE.PLAYING) {
      this.holdStart(d);
      if (this.preload[d]) {
        // Preload finished buffering — hold it, silent and ready.
        this.preload[d] = false;
        try {
          p?.pauseVideo();
          p?.unMute();
        } catch {}
        this.patchDeck(d, { buffering: false, playing: false, duration: this.dur(d) });
        return;
      }
      this.errorStreak = 0;
      this.resumeTries[d] = 0;
      const rate = this.state.decks[d].rate;
      if (rate !== 1) {
        try {
          p?.setPlaybackRate(rate);
        } catch {}
      }
      this.patchDeck(d, { playing: true, buffering: false, duration: this.dur(d) });
      this.set({ needsGesture: false });
    } else if (s === YT_STATE.PAUSED) {
      if (this.preload[d]) return;
      // For a file it was the listener: a call, or headphones that were pulled out.
      if (isFile(this.state.decks[d].track)) this.intent[d] = false;
      if (this.intent[d]) {
        // We didn't ask for this pause — the browser did (backgrounded tab,
        // screen lock, audio focus). Try to keep the music going.
        window.setTimeout(() => {
          if (this.intent[d] && !this.state.decks[d].playing) this.resume(d);
        }, 400);
        return;
      }
      this.patchDeck(d, { playing: false, buffering: false });
    } else if (s === YT_STATE.BUFFERING) {
      this.patchDeck(d, { buffering: true });
    } else if (s === YT_STATE.CUED || s === YT_STATE.UNSTARTED) {
      this.patchDeck(d, { buffering: false });
    } else if (s === YT_STATE.ENDED) {
      if (this.state.repeat === "one" && !this.mix) {
        this.seek(d, 0);
        this.play(d);
        return;
      }
      if (!this.mix && this.live() === d && this.again(d)) {
        this.play(d);
        return;
      }
      this.patchDeck(d, { playing: false, buffering: false });
      this.intent[d] = false;
      this.spent[d] = true;
      if (this.mix) return;
      // The audible deck ended without a mix (short track, seek to the
      // end, AutoMix off): keep the radio going.
      if (this.live() === d || !this.state.decks[d === 0 ? 1 : 0].playing) {
        const other: Side = d === 0 ? 1 : 0;
        const o = this.state.decks[other];
        if (o.track && !this.spent[other] && !o.playing && !o.buffering) this.mixTo(other, 0.8);
        else {
          const t = this.pickNext(this.state.decks[d].track);
          if (t) this.load(d, t, { play: true });
        }
      }
    }
  }

  private onError(d: Side, code?: number) {
    const deck = this.state.decks[d];
    if (!deck.track) return;
    console.debug(`[wubz] deck ${d} video ${deck.track.videoIds[this.videoIdx[d]]} error ${code} (${deck.track.title})`);
    this.videoIdx[d] += 1;
    if (this.videoIdx[d] < deck.track.videoIds.length) {
      this.startVideo(d, deck.track.videoIds[this.videoIdx[d]], this.intent[d], this.startAt[d]);
      return;
    }
    // Every upload for this song refused to play here — skip it.
    this.errorStreak += 1;
    if (this.errorStreak > 6) {
      this.patchDeck(d, { buffering: false, playing: false });
      return;
    }
    const wanted = this.intent[d];
    if (this.state.remix.on) {
      this.remixPreparing = false;
      void this.prepareRemix(d, wanted);
      return;
    }
    const t = this.pickNext(deck.track);
    if (t) this.load(d, t, { play: wanted });
  }

  /** Seconds into the song on deck `d` right now, from the player itself. */
  now(d: Side): number {
    const { time, track } = this.state.decks[d];
    if (!track || this.preload[d] || this.startAt[d] > 0) return time;
    try {
      const t = this.players[d]?.getCurrentTime();
      return typeof t === "number" && Number.isFinite(t) ? t : time;
    } catch {
      return time;
    }
  }

  private dur(d: Side) {
    try {
      const v = this.players[d]?.getDuration() ?? 0;
      return v > 0 ? Math.round(v) : this.state.decks[d].duration;
    } catch {
      return this.state.decks[d].duration;
    }
  }

  private lastPosition = 0;

  private updatePositionState() {
    const now = Date.now();
    if (now - this.lastPosition < 1000 || !("mediaSession" in navigator)) return;
    this.lastPosition = now;
    const L = this.state.decks[this.live()];
    if (!L.track || L.duration <= 0 || !this.wantsPlay()) return;
    try {
      navigator.mediaSession.setPositionState({
        duration: L.duration,
        position: Math.min(L.duration, Math.max(0, L.time)),
        playbackRate: L.rate || 1,
      });
    } catch {}
  }

  private tick() {
    if (this.state.sleepAt && Date.now() >= this.state.sleepAt) {
      this.set({ sleepAt: null, sleepFor: null });
      this.halt();
    }
    this.updatePositionState();
    let decks = this.state.decks;
    let changed = false;
    for (const d of [0, 1] as Side[]) {
      const p = this.players[d];
      // Until a song really starts, its clock reads 0 and not where it will start.
      if (!p || this.preload[d] || this.startAt[d] > 0) continue;
      const deck = decks[d];
      if (!deck.playing && !deck.buffering) continue;
      try {
        const time = p.getCurrentTime();
        const duration = this.dur(d);
        if (Math.abs(time - deck.time) > 0.05 || duration !== deck.duration) {
          if (!changed) decks = [...decks] as [DeckState, DeckState];
          decks[d] = { ...deck, time, duration };
          changed = true;
        }
      } catch {}
    }
    if (changed) this.set({ decks });

    const live = this.live();
    const L = this.state.decks[live];

    if (this.onPhoneDeck(live)) return; // the app ends and repeats songs itself
    if (this.mix || !L.playing || L.duration <= 0) return;
    if (this.state.remix.on) {
      this.remixTick(live, L);
      return;
    }
    const remaining = (L.duration - L.time) / (L.rate || 1);
    const { loop, played, times } = this.state;
    if (loop?.end != null) {
      if (L.time >= Math.min(loop.end, L.duration - 0.8)) this.seek(live, loop.start);
      return;
    }
    if (played + 1 < times) {
      if (remaining < 0.8) this.again(live);
      return;
    }
    if (this.state.repeat === "one") {
      if (remaining < 0.8) this.seek(live, 0);
      return;
    }
    // An iPhone can't fade: the next song starts when this one ends, also behind a locked screen.
    if (isFile(L.track) && !this.fades) return;
    const other: Side = live === 0 ? 1 : 0;
    const O = this.state.decks[other];
    // Warm the next track on the idle deck well before the mix point.
    if (remaining < 45 && (!O.track || this.spent[other]) && !O.playing) {
      const t = this.pickNext(L.track);
      if (t) this.load(other, t, { play: false });
      return;
    }
    if (this.state.mixLen > 0 && remaining <= this.state.mixLen + 0.3 && O.track && !this.spent[other]) {
      this.mixTo(other, Math.max(1, Math.min(this.state.mixLen, remaining - 0.3)));
    }
  }

  // ---------- persistence ----------
  save = () => {
    try {
      const { decks, xf, shuffle, queue, repeat } = this.state;
      const deck = (d: DeckState) => (d.track ? { id: d.track.id, t: Math.round(d.time) } : undefined);
      const data: Saved = {
        a: deck(decks[0]),
        b: deck(decks[1]),
        live: this.live(),
        xf,
        shuffle,
        repeat,
        context: this.context === CATALOG ? undefined : this.context.slice(0, 300).map((t) => t.id),
        queue: queue.map((q) => q.id),
        savedAt: Date.now(),
      };
      localStorage.setItem(SAVE_KEY, JSON.stringify(data));
    } catch {}
  };

  private restore(load = true) {
    let s: Saved = {};
    try {
      s = JSON.parse(localStorage.getItem(SAVE_KEY) ?? "{}") as Saved;
    } catch {}
    const fresh = s.savedAt && Date.now() - s.savedAt < 14 * 864e5;
    if (fresh) {
      this.set({
        xf: typeof s.xf === "number" ? s.xf : 0,
        shuffle: !!s.shuffle,
        repeat: s.repeat === "one" || s.repeat === "all" ? s.repeat : "off",
        queue: (s.queue ?? []).map((id) => TRACK_BY_ID.get(id)).filter((t): t is Track => !!t),
      });
    }
    const known = (s.context ?? []).map((id) => TRACK_BY_ID.get(id)).filter((t): t is Track => !!t);
    if (fresh && known.length) this.context = known;
    if (!load) return;
    const a = fresh && s.a ? TRACK_BY_ID.get(s.a.id) : undefined;
    const b = fresh && s.b ? TRACK_BY_ID.get(s.b.id) : undefined;
    const live: Side = fresh && s.live === 1 && b ? 1 : 0;
    if (a || b) {
      // Restore the songs paused: opening the page never starts sound on its own.
      // The app has one player, so there only the song that was on.
      if (a && !(this.phone && live === 1)) this.load(0, a, { at: s.a!.t });
      if (b && !(this.phone && live === 0 && a)) this.load(1, b, { at: s.b!.t });
      if (live === 1 && !a) this.setXf(1);
    } else {
      // First visit: open with one of the biggest hits.
      this.load(0, HITS[Math.floor(Math.random() * 20)]);
      this.setXf(0);
    }
    // Nothing autoplays: show the "tap to play" card until the user starts a song.
    this.set({ needsGesture: true });
  }
}

let engine: DJEngine | null = null;
export function getEngine() {
  if (!engine) engine = new DJEngine();
  return engine;
}

/** Engine state for React. Pass clock = true only where time is displayed. */
export function useEngine(clock = false) {
  const e = getEngine();
  const get = clock ? e.getSnapshot : e.getSlow;
  return useSyncExternalStore(e.subscribe, get, get);
}

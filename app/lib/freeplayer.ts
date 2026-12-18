// Player for songs that are real audio files (Creative Commons, artist-approved).
// A plain <audio> element keeps playing when the app is minimized or the
// phone is locked, which the YouTube decks cannot do.

export type FreeTrack = {
  id: string;
  title: string;
  artist: string;
  image: string;
  audio: string;
  duration: number;
  /** Page to credit and link back to. */
  link?: string;
  /** Licence URL. */
  license?: string;
};

export type FreeState = {
  list: FreeTrack[];
  index: number;
  /** null = this player is closed and the decks own the app. */
  track: FreeTrack | null;
  playing: boolean;
  time: number;
  duration: number;
  error: string | null;
};

const IDLE: FreeState = {
  list: [],
  index: -1,
  track: null,
  playing: false,
  time: 0,
  duration: 0,
  error: null,
};

class FreePlayer {
  private state = IDLE;
  private subs = new Set<() => void>();
  private el: HTMLAudioElement | null = null;
  private failures = 0;

  subscribe = (fn: () => void) => {
    this.subs.add(fn);
    return () => {
      this.subs.delete(fn);
    };
  };
  get = () => this.state;
  server = () => IDLE;

  private set(p: Partial<FreeState>) {
    this.state = { ...this.state, ...p };
    this.subs.forEach((f) => f());
  }

  private audio() {
    if (this.el) return this.el;
    const a = new Audio();
    a.preload = "auto";
    a.addEventListener("playing", () => {
      this.failures = 0;
      this.set({ playing: true, error: null });
      this.position();
    });
    a.addEventListener("pause", () => {
      if (!a.ended) this.set({ playing: false });
    });
    a.addEventListener("timeupdate", () => this.set({ time: a.currentTime }));
    a.addEventListener("durationchange", () => {
      if (Number.isFinite(a.duration)) this.set({ duration: a.duration });
    });
    a.addEventListener("seeked", () => this.position());
    // Start the next song inside the event itself: a locked phone may not
    // run timers, and iOS only lets the same element carry on.
    a.addEventListener("ended", () => this.step(1));
    a.addEventListener("error", () => {
      if (!this.state.track) return;
      this.failures += 1;
      if (this.failures < 3 && this.state.list.length > 1) this.step(1);
      else this.set({ playing: false, error: "Can’t play this song. Check your connection." });
    });
    this.el = a;
    return a;
  }

  private start(index: number) {
    const track = this.state.list[index];
    if (!track) return;
    const a = this.audio();
    this.set({ index, track, time: 0, duration: track.duration, playing: true, error: null });
    a.src = track.audio;
    this.run(a);
    this.session(track);
  }

  private run(a: HTMLAudioElement) {
    a.play().catch((e: unknown) => {
      // AbortError = another song replaced this one; load errors fire "error".
      if (e instanceof DOMException && e.name === "NotAllowedError") this.set({ playing: false });
    });
  }

  play(list: FreeTrack[], track: FreeTrack) {
    this.failures = 0;
    this.set({ list });
    this.start(Math.max(0, list.findIndex((t) => t.id === track.id)));
  }

  resume = () => {
    if (!this.state.track) return;
    const a = this.audio();
    if (a.error) this.start(this.state.index);
    else this.run(a);
  };
  pause = () => this.el?.pause();
  toggle = () => (this.state.playing ? this.pause() : this.resume());

  /** Next / previous, wrapping around the list. */
  step = (dir: 1 | -1) => {
    const { list, index } = this.state;
    if (!list.length) return;
    if (dir === -1 && this.el && this.el.currentTime > 4) this.seek(0);
    else this.start((index + dir + list.length) % list.length);
  };

  seek = (t: number) => {
    if (!this.el) return;
    this.el.currentTime = Math.min(Math.max(0, t), this.state.duration || t);
    this.set({ time: this.el.currentTime });
  };

  close = () => {
    if (!this.state.track) return;
    this.set(IDLE);
    if (this.el) {
      this.el.pause();
      this.el.removeAttribute("src");
      this.el.load();
    }
  };

  // ---------- lock screen ----------
  private session(t: FreeTrack) {
    if (!("mediaSession" in navigator)) return;
    const ms = navigator.mediaSession;
    try {
      ms.metadata = new MediaMetadata({
        title: t.title,
        artist: t.artist,
        album: "WUBZ",
        artwork: t.image ? [{ src: t.image, sizes: "300x300" }] : [],
      });
      // The element reports play/pause by itself.
      ms.playbackState = "none";
    } catch {}
    const on = (a: MediaSessionAction, h: MediaSessionActionHandler) => {
      try {
        ms.setActionHandler(a, h);
      } catch {}
    };
    on("play", this.resume);
    on("pause", () => this.pause());
    on("nexttrack", () => this.step(1));
    on("previoustrack", () => this.step(-1));
    on("seekto", (d) => d.seekTime != null && this.seek(d.seekTime));
  }

  private position() {
    const a = this.el;
    if (!a || !Number.isFinite(a.duration) || !("mediaSession" in navigator)) return;
    try {
      navigator.mediaSession.setPositionState({
        duration: a.duration,
        position: Math.min(a.currentTime, a.duration),
        playbackRate: a.playbackRate,
      });
    } catch {}
  }
}

export const freePlayer = new FreePlayer();

"use client";

import { Activity, useCallback, useDeferredValue, useEffect, useLayoutEffect, useMemo, useRef, useState, useSyncExternalStore } from "react";
import dynamic from "next/dynamic";
import { flushSync } from "react-dom";
import { ARTIST_BY_NAME, primaryArtist, thumb, type Track } from "../lib/catalog";
import { getEngine, useEngine } from "../lib/engine";
import { isFile, loadFiles, useFiles } from "../lib/files";
import { resumeImports } from "../lib/importer";
import { fetchLyrics } from "../lib/lyrics";
import { fromYouTube } from "../lib/outside";
import { landed, morph, watchPresses } from "../lib/morph";
import { go, usePath } from "../lib/nav";
import { inPhoneApp } from "../lib/phone";
import { radio } from "../lib/similar";
import { stoppedAway } from "../lib/timing";
import { applyLook, pushRecent, setSettings, toggleLike, userStore } from "../lib/userdata";
import { DeckSeek, Transport, Volume } from "./controls";
import { ClockIcon, DiscoverIcon, HeartIcon, HomeIcon, ImportIcon, LibraryNavIcon, QueueIcon, RemixIcon, SearchNavIcon, SettingsIcon, VideoIcon } from "./icons";
import Logo from "./Logo";
import Opening from "./Opening";
import QueueView from "./QueueView";
import { ArtistScreen, Discover, HistoryScreen, Home, LibraryScreen, LikedScreen, PlaylistScreen } from "./screens";
import { ActionsCtx, Art, LikesCtx, NowCtx, Toasts, toast, type Actions } from "./ui";

// Not needed to show the first screen, so they come right after it.
const PlayerSheet = dynamic(() => import("./PlayerSheet"));
const RemixScreen = dynamic(() => import("./RemixScreen"));
const SearchScreen = dynamic(() => import("./SearchScreen"));
// Opened now and then: loaded when they are.
const AndroidScreen = dynamic(() => import("./AndroidScreen"));
const FilesScreen = dynamic(() => import("./FilesScreen"));
const ImportScreen = dynamic(() => import("./ImportScreen"));
const SettingsScreen = dynamic(() => import("./SettingsScreen"));

/** `phone`: in the bottom bar. The rest is on Home and in Library there. */
const NAV: { to: string; label: string; phone?: boolean; icon: (on: boolean) => React.ReactNode }[] = [
  { to: "/", label: "Home", phone: true, icon: (on) => <HomeIcon filled={on} /> },
  { to: "/discover", label: "Discover", phone: true, icon: () => <DiscoverIcon /> },
  { to: "/search", label: "Search", phone: true, icon: () => <SearchNavIcon /> },
  { to: "/remix", label: "Remix", phone: true, icon: () => <RemixIcon /> },
  { to: "/library", label: "Library", phone: true, icon: (on) => <LibraryNavIcon filled={on} /> },
  { to: "/liked", label: "Liked songs", icon: (on) => <HeartIcon filled={on} /> },
  { to: "/history", label: "History", icon: () => <ClockIcon /> },
  { to: "/queue", label: "Queue", icon: () => <QueueIcon /> },
  { to: "/import/spotify", label: "Import playlist", icon: () => <ImportIcon /> },
  { to: "/youtube", label: "YouTube", icon: () => <VideoIcon size={24} /> },
  { to: "/settings", label: "Settings", icon: () => <SettingsIcon /> },
];
/** These stay mounted while hidden, so going back to them is instant. */
const KEPT = ["/", "/discover", "/search", "/remix", "/library"];
const TITLES = new Map(NAV.map((n) => [n.to, n.label]));

const order = (path: string) => {
  const i = NAV.findIndex((n) => n.to === path);
  return i < 0 ? NAV.length : i;
};

/** Screens slide the way their buttons sit in the menu. */
function useWay(at: string) {
  const [way, setWay] = useState<{ page: string; dir: "on" | "back" }>({ page: at, dir: "on" });
  if (way.page !== at) setWay({ page: at, dir: order(at) < order(way.page) ? "back" : "on" });
  return way.dir;
}

/** Puts YouTube's own player over the spot the full player leaves for it. */
function useVideoSpot(on: boolean, host: React.RefObject<HTMLElement | null>) {
  useLayoutEffect(() => {
    const spot = on && document.getElementById("video-spot");
    const el = host.current;
    if (!spot || !el) return;
    let frame = 0;
    let still = 0;
    let last = "";
    // Follows the player while it slides open or is pulled, and rests once nothing moves.
    const follow = () => {
      const r = spot.getBoundingClientRect();
      const at = `${r.left},${r.top},${r.width},${r.height}`;
      if (at !== last) {
        last = at;
        still = 0;
        Object.assign(el.style, { left: "0", top: "0", width: `${r.width}px`, height: `${r.height}px`, transform: `translate(${r.left}px, ${r.top}px)` });
      }
      frame = ++still < 30 ? requestAnimationFrame(follow) : 0;
    };
    const wake = () => {
      still = 0;
      if (!frame) frame = requestAnimationFrame(follow);
    };
    const MOVES = ["pointerdown", "pointermove", "click", "keydown", "scroll", "transitionrun", "transitionend"];
    const quiet = { capture: true, passive: true };
    MOVES.forEach((m) => document.addEventListener(m, wake, quiet));
    window.addEventListener("resize", wake);
    const sizes = new ResizeObserver(wake);
    sizes.observe(spot);
    follow();
    el.classList.add("on");
    return () => {
      cancelAnimationFrame(frame);
      sizes.disconnect();
      window.removeEventListener("resize", wake);
      MOVES.forEach((m) => document.removeEventListener(m, wake, quiet));
      el.classList.remove("on");
      el.removeAttribute("style");
    };
  }, [on, host]);
}

export default function MusicApp({ path: first }: { path: string }) {
  const engine = getEngine();
  const s = useEngine();
  const user = useSyncExternalStore(userStore.subscribe, userStore.get, userStore.server);
  const { settings } = user;
  const hostA = useRef<HTMLDivElement | null>(null);
  const hostB = useRef<HTMLDivElement | null>(null);
  const scrollRef = useRef<HTMLElement | null>(null);

  const url = usePath(first);
  // The bar reacts at once; the screen follows as soon as it is ready.
  const shown = useDeferredValue(url);
  const at = url.split("?")[0];
  const [page, search = ""] = shown.split("?");
  const query = useMemo(() => new URLSearchParams(search), [search]);

  const [sheet, setSheet] = useState(false);
  const [video, setVideo] = useState(false);
  const [from, setFrom] = useState("WUBZ");
  const way = useWay(at);
  useFiles(); // lists that hold files show them once they are found

  useEffect(() => {
    if (!hostA.current || !hostB.current) return;
    const hosts: [HTMLElement, HTMLElement] = [hostA.current.firstElementChild as HTMLElement, hostB.current.firstElementChild as HTMLElement];
    // The last song may be a file. A browser that is slow to find them doesn't hold up the music.
    void Promise.race([loadFiles(), new Promise((r) => setTimeout(r, 800))]).then(() => engine.start(hosts));
    applyLook();
    resumeImports();
  }, [engine]);

  // Settings that the player follows.
  useEffect(() => engine.setCrossfade(settings.crossfade), [engine, settings.crossfade]);
  useEffect(() => engine.setAutoplay(settings.autoplay), [engine, settings.autoplay]);
  useEffect(() => engine.setVolume(settings.volume), [engine, settings.volume]);
  useEffect(() => engine.setRemixOptions({ segLen: settings.remixSeconds, fx: settings.dropSounds }), [engine, settings.remixSeconds, settings.dropSounds]);

  const live = engine.live();
  const deck = s.decks[live];
  const track = deck.track;
  const sound = track ? user.sounds[track.id] : undefined;
  const speed = sound?.speed ?? settings.speed;
  useEffect(() => engine.setSpeed(speed), [engine, speed]);
  const trackId = track?.id;
  useEffect(() => {
    if (trackId) engine.newSong(userStore.get().sounds[trackId]?.times ?? 1);
  }, [engine, trackId]);
  const anyPlaying = s.decks[0].playing || s.decks[1].playing;
  const likes = useMemo(() => new Set(user.likes), [user.likes]);
  const showVideo = !isFile(track) && !inPhoneApp() && (video || (!!track && fromYouTube(track)));
  useVideoSpot(sheet && showVideo, live === 0 ? hostA : hostB);

  // Remember what actually got played.
  useEffect(() => {
    if (track && deck.playing) pushRecent(track.id);
  }, [track, deck.playing]);

  // Warm lyrics for this song and the next, so they show at once.
  const ta = s.decks[0].track;
  const tb = s.decks[1].track;
  useEffect(() => {
    if (ta) fetchLyrics(ta);
    if (tb) fetchLyrics(tb);
  }, [ta, tb]);

  useEffect(watchPresses, []);
  useLayoutEffect(() => {
    scrollRef.current?.scrollTo({ top: 0 });
    landed();
  }, [shown]);
  useEffect(() => {
    if (page === "/search" || page === "/youtube") document.getElementById("app-search")?.focus({ preventScroll: true });
  }, [page]);

  const visit = useCallback((to: string) => {
    setSheet(false);
    go(to);
  }, []);
  // The small player grows into the big one and back. YouTube's video can't be part of that.
  const showSheet = useCallback((open: boolean) => {
    const change = () => flushSync(() => setSheet(open));
    if (document.querySelector(".yt-host.on, #video-spot")) change();
    else morph("player", change);
  }, []);

  const actions = useMemo<Actions>(
    () => ({
      play: (list, t, src) => {
        setFrom(src);
        engine.playFrom(list, t);
      },
      playNext: (t: Track) => engine.enqueueNext(t),
      enqueue: (t: Track) => engine.enqueue(t),
      like: toggleLike,
      radio: (t) => {
        setFrom(`${t.title} radio`);
        const list = [t, ...radio(t)];
        // The song that is already on keeps playing; only what follows changes.
        if (engine.getSnapshot().decks[engine.live()].track?.id === t.id) engine.setContext(list);
        else engine.playFrom(list, t);
        toast(`Radio from ${t.title}`);
      },
      openArtist: (name) => {
        const key = ARTIST_BY_NAME.has(name) ? name : primaryArtist(name);
        if (ARTIST_BY_NAME.has(key)) visit(`/artist?name=${encodeURIComponent(key)}`);
      },
      openPlaylist: (id) => visit(`/playlist?id=${id}`),
      openAndroid: () => visit("/android"),
    }),
    [engine, visit],
  );

  // ----- keyboard shortcuts -----
  useEffect(() => {
    if (!settings.shortcuts) return;
    const onKey = (e: KeyboardEvent) => {
      const el = e.target as HTMLElement;
      if (/^(INPUT|TEXTAREA|SELECT)$/.test(el.tagName)) {
        if (e.key === "Escape") el.blur();
        return;
      }
      if (e.metaKey || e.ctrlKey || e.altKey || e.defaultPrevented || document.querySelector("dialog[open]")) return;
      const d = engine.live();
      const { time, track: now } = engine.getSnapshot().decks[d];
      const volume = (by: number) => setSettings({ volume: Math.min(1, Math.max(0, Math.round((userStore.get().settings.volume + by) * 100) / 100)) });
      const keys: Record<string, () => void> = {
        " ": () => engine.toggle(d),
        arrowright: () => engine.seek(d, time + 10),
        arrowleft: () => engine.seek(d, Math.max(0, time - 10)),
        arrowup: () => volume(0.05),
        arrowdown: () => volume(-0.05),
        n: () => engine.next(),
        p: () => engine.prev(),
        l: () => now && toggleLike(now.id),
        q: () => visit("/queue"),
        f: () => showSheet(!document.querySelector(".sheet.open")),
        escape: () => document.querySelector(".sheet.open") && showSheet(false),
        "/": () => visit("/search"),
      };
      const k = e.key.toLowerCase();
      // Space on a focused button presses that button.
      if (!keys[k] || (k === " " && el.closest("button, a"))) return;
      e.preventDefault();
      keys[k]();
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [engine, visit, showSheet, settings.shortcuts]);

  // iPhones stop YouTube's player behind a locked screen. Say so once, with what does go on.
  useEffect(() => {
    if (inPhoneApp() || !/iPhone|iPad|iPod/.test(navigator.userAgent)) return;
    let left: { at: number; id: string; time: number } | null = null;
    let timer = 0;
    const look = () => {
      window.clearTimeout(timer);
      const d = engine.live();
      const on = engine.getSnapshot().decks[d].track;
      if (document.visibilityState === "hidden") {
        left = on && !isFile(on) && engine.wantsPlay() ? { at: Date.now(), id: on.id, time: engine.now(d) } : null;
        return;
      }
      const was = left;
      left = null;
      // Another song, or paused by the listener: nothing to explain.
      if (!was || on?.id !== was.id || !engine.wantsPlay()) return;
      const away = (Date.now() - was.at) / 1000;
      // YouTube's player needs a moment to say where it is.
      timer = window.setTimeout(() => {
        const { track: still, rate } = engine.getSnapshot().decks[d];
        if (still?.id !== was.id || !stoppedAway(away, engine.now(d) - was.time, rate)) return;
        document.removeEventListener("visibilitychange", look);
        toast("iPhone paused this YouTube song. Your own music files keep playing.", { label: "My files", run: () => visit("/files") });
      }, 1200);
    };
    document.addEventListener("visibilitychange", look);
    return () => {
      window.clearTimeout(timer);
      document.removeEventListener("visibilitychange", look);
    };
  }, [engine, visit]);

  // The iPhone app says when it could not play.
  useEffect(() => {
    if (s.problem) toast(s.problem);
  }, [s.problem]);

  // ----- Media Session -----
  useEffect(() => {
    if (track && anyPlaying) document.title = `${track.title} · ${track.artist} | WUBZ`;
    else document.title = TITLES.has(at) && at !== "/" ? `${TITLES.get(at)} | WUBZ` : "WUBZ | Music. Unlimited.";
  }, [track, anyPlaying, at]);
  useEffect(() => {
    if (!track) return;
    if (!("mediaSession" in navigator)) return;
    try {
      navigator.mediaSession.metadata = new MediaMetadata({
        title: track.title,
        artist: track.artist,
        album: "WUBZ",
        artwork: [isFile(track) ? { src: thumb(track), sizes: "512x512", type: "image/png" } : { src: thumb(track, "hq"), sizes: "480x360", type: "image/jpeg" }],
      });
    } catch {}
  }, [track]);
  useEffect(() => {
    if (!("mediaSession" in navigator)) return;
    const ms = navigator.mediaSession;
    try {
      ms.playbackState = anyPlaying ? "playing" : "paused";
    } catch {}
    const set = (a: MediaSessionAction, h: MediaSessionActionHandler) => {
      try {
        ms.setActionHandler(a, h);
      } catch {}
    };
    set("play", () => engine.play(engine.live()));
    set("pause", () => engine.pause(engine.live()));
    set("nexttrack", () => engine.next());
    set("previoustrack", () => engine.prev());
    set("seekto", (d) => d.seekTime != null && engine.seek(engine.live(), d.seekTime));
  }, [engine, anyPlaying]);

  const closeSheet = useCallback(() => showSheet(false), [showSheet]);
  const artist = page === "/artist" ? ARTIST_BY_NAME.get(query.get("name") ?? "") : undefined;

  const other = () => {
    if (page === "/liked") return <LikedScreen likes={user.likes} />;
    if (page === "/history") return <HistoryScreen user={user} />;
    if (page === "/settings") return <SettingsScreen user={user} />;
    if (page === "/android") return <AndroidScreen />;
    if (page === "/files") return <FilesScreen />;
    if (page === "/import/spotify") return <ImportScreen key={search} url={query.get("url") ?? ""} />;
    if (page === "/youtube") return <SearchScreen youtube searches={user.searches} playlists={user.playlists} />;
    if (page === "/playlist") return <PlaylistScreen query={query} playlists={user.playlists} />;
    if (page === "/queue")
      return (
        <div className="screen">
          <h1>Queue</h1>
          <QueueView from={from} />
        </div>
      );
    if (artist) return <ArtistScreen key={artist.name} artist={artist} likes={user.likes} />;
    if (page === "/artist") return <p className="screen empty">This artist isn’t on WUBZ.</p>;
    return null;
  };

  return (
    <ActionsCtx.Provider value={actions}>
      <LikesCtx.Provider value={likes}>
        <NowCtx.Provider value={track?.id ?? null}>
          <div className="shell">
            {/* YouTube swaps the inner element for its player. */}
            <div ref={hostA} className="yt-host">
              <div />
            </div>
            <div ref={hostB} className="yt-host">
              <div />
            </div>

            <nav className="nav glass" aria-label="Main">
              <div className="logo">
                <Logo size={34} />
                <span>
                  WUBZ
                  <small>Music. Unlimited.</small>
                </span>
              </div>
              {NAV.map((n) => (
                <a
                  key={n.to}
                  href={n.to}
                  className={`${at === n.to ? "on" : ""} ${n.phone ? "" : "wide-only"}`}
                  aria-current={at === n.to ? "page" : undefined}
                  title={n.label}
                  onClick={(e) => {
                    if (e.metaKey || e.ctrlKey || e.shiftKey) return;
                    e.preventDefault();
                    visit(n.to);
                  }}
                >
                  {n.icon(at === n.to)}
                  <span>{n.label}</span>
                </a>
              ))}
            </nav>

            <main className="content" ref={scrollRef} data-way={way}>
              {other()}
              {KEPT.map((to) => (
                <Activity key={to} mode={to === page ? "visible" : "hidden"}>
                  {to === "/" ? (
                    <Home user={user} />
                  ) : to === "/discover" ? (
                    <Discover recents={user.recents} />
                  ) : to === "/search" ? (
                    <SearchScreen youtube={false} searches={user.searches} playlists={user.playlists} />
                  ) : to === "/remix" ? (
                    <RemixScreen likes={user.likes} playlists={user.playlists} />
                  ) : (
                    <LibraryScreen user={user} />
                  )}
                </Activity>
              ))}
            </main>

            {track && (
              <div className="mini glass" onClick={() => showSheet(true)}>
                <button type="button" className="mini-open" aria-label="Open player">
                  <Art track={track} />
                  <span className="mini-text">
                    <b>{track.title}</b>
                    <small>{track.artist}</small>
                  </span>
                </button>
                <Transport deck={deck} side={live} shuffle={s.shuffle} repeat={s.repeat} />
                <DeckSeek side={live} active={!sheet} />
                <div className="mini-tools" onClick={(e) => e.stopPropagation()}>
                  <button type="button" className={`icon-btn ${likes.has(track.id) ? "on" : ""}`} aria-label={likes.has(track.id) ? "Unlike" : "Like"} onClick={() => toggleLike(track.id)}>
                    <HeartIcon size={20} filled={likes.has(track.id)} />
                  </button>
                  <button type="button" className="icon-btn" aria-label="Queue" onClick={() => visit("/queue")}>
                    <QueueIcon size={20} />
                  </button>
                  <Volume value={settings.volume} />
                </div>
              </div>
            )}

            <PlayerSheet
              open={sheet}
              deck={deck}
              side={live}
              from={from}
              shuffle={s.shuffle}
              repeat={s.repeat}
              settings={settings}
              sound={sound}
              playlists={user.playlists}
              video={showVideo}
              onVideo={setVideo}
              onClose={closeSheet}
            />

            <Opening />
            <Toasts />

            {s.failed && (
              <div className="notice" role="status">
                Can’t reach YouTube. Retrying…
              </div>
            )}
          </div>
        </NowCtx.Provider>
      </LikesCtx.Provider>
    </ActionsCtx.Provider>
  );
}

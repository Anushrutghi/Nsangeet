"use client";

import Image from "next/image";
import {
  Activity,
  useCallback,
  useDeferredValue,
  useEffect,
  useLayoutEffect,
  useMemo,
  useRef,
  useState,
  useSyncExternalStore,
} from "react";
import { PLAYLISTS, primaryArtist, thumb, type Lang, type Track } from "../lib/catalog";
import { getEngine, useEngine } from "../lib/engine";
import { pushRecent, toggleLike, userStore } from "../lib/userdata";
import { HomeIcon, LibraryNavIcon, SearchNavIcon } from "./icons";
import { fetchLyrics } from "./Lyrics";
import PlayerSheet, { DeckSeek, Transport } from "./PlayerSheet";
import { ARTIST_BY_NAME, ArtistScreen, Home, LibraryScreen, PlaylistScreen, SearchScreen } from "./screens";
import { ActionsCtx, Art, LikesCtx, NowCtx, type Actions } from "./ui";

type Tab = "home" | "search" | "library";

const NAV: { id: Tab; label: string }[] = [
  { id: "home", label: "Home" },
  { id: "search", label: "Search" },
  { id: "library", label: "Library" },
];

function NavIcon({ id, on }: { id: Tab; on: boolean }) {
  if (id === "home") return <HomeIcon filled={on} />;
  if (id === "search") return <SearchNavIcon />;
  return <LibraryNavIcon filled={on} />;
}

const focusSearch = () => window.setTimeout(() => document.getElementById("app-search")?.focus(), 60);

export default function MusicApp() {
  const engine = getEngine();
  const s = useEngine();
  const user = useSyncExternalStore(userStore.subscribe, userStore.get, userStore.server);
  const hostA = useRef<HTMLDivElement | null>(null);
  const hostB = useRef<HTMLDivElement | null>(null);
  const scrollRef = useRef<HTMLElement | null>(null);

  const [tab, setTab] = useState<Tab>("home");
  // The tab bar reacts at once; the screen follows as soon as it is ready.
  const shownTab = useDeferredValue(tab);
  const [artist, setArtist] = useState<string | null>(null);
  const [playlist, setPlaylist] = useState<string | null>(null);
  const [lang, setLangState] = useState<Lang | "all">("all");
  const [sheet, setSheet] = useState(false);
  const [from, setFrom] = useState("WUBZ");

  useEffect(() => {
    if (!hostA.current || !hostB.current) return;
    engine.start([hostA.current, hostB.current]);
    const saved = engine.savedLang;
    if (saved !== "all") {
      const t = window.setTimeout(() => setLangState(saved), 0);
      return () => window.clearTimeout(t);
    }
  }, [engine]);

  const setLang = useCallback(
    (l: Lang | "all") => {
      setLangState(l);
      engine.setSavedLang(l);
    },
    [engine],
  );

  const live = engine.live();
  const deck = s.decks[live];
  const track = deck.track;
  const anyPlaying = s.decks[0].playing || s.decks[1].playing;
  const likes = useMemo(() => new Set(user.likes), [user.likes]);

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

  // Scroll to top when switching screens.
  useLayoutEffect(() => {
    scrollRef.current?.scrollTo({ top: 0 });
  }, [shownTab, artist, playlist]);

  const actions = useMemo<Actions>(
    () => ({
      play: (list, t, src) => {
        setFrom(src);
        engine.playFrom(list, t);
      },
      playNext: (t: Track) => engine.enqueueNext(t),
      enqueue: (t: Track) => engine.enqueue(t),
      like: toggleLike,
      openArtist: (name) => {
        const key = ARTIST_BY_NAME.has(name) ? name : primaryArtist(name);
        if (!ARTIST_BY_NAME.has(key)) return;
        setArtist(key);
        setPlaylist(null);
        setSheet(false);
      },
      openPlaylist: (id) => {
        setPlaylist(id);
        setArtist(null);
        setSheet(false);
      },
    }),
    [engine],
  );

  const closeOverlay = useCallback(() => {
    setArtist(null);
    setPlaylist(null);
  }, []);

  const goTab = useCallback(
    (t: Tab) => {
      setTab(t);
      closeOverlay();
      setSheet(false);
      if (t === "search") focusSearch();
    },
    [closeOverlay],
  );

  // ----- keyboard shortcuts -----
  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      const el = e.target as HTMLElement;
      if (el.tagName === "INPUT") {
        if (e.key === "Escape") el.blur();
        return;
      }
      if (e.metaKey || e.ctrlKey || e.altKey) return;
      const d = engine.live();
      const time = engine.getSnapshot().decks[d].time;
      const k = e.key.toLowerCase();
      if (k === " ") {
        // Space on a focused button presses that button.
        if (el.tagName === "BUTTON") return;
        e.preventDefault();
        engine.toggle(d);
      } else if (k === "arrowright") engine.seek(d, time + 10);
      else if (k === "arrowleft") engine.seek(d, Math.max(0, time - 10));
      else if (k === "n") engine.next();
      else if (k === "p") engine.prev();
      else if (k === "escape") setSheet(false);
      else if (k === "/") {
        e.preventDefault();
        goTab("search");
      }
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [engine, goTab]);

  // ----- Media Session -----
  useEffect(() => {
    if (!track) return;
    document.title = `${track.title} · ${track.artist} — WUBZ`;
    if (!("mediaSession" in navigator)) return;
    try {
      navigator.mediaSession.metadata = new MediaMetadata({
        title: track.title,
        artist: track.artist,
        album: "WUBZ",
        artwork: [{ src: thumb(track, "hq"), sizes: "480x360", type: "image/jpeg" }],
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

  const dequeue = useCallback((id: string) => engine.dequeue(id), [engine]);
  const clearQueue = useCallback(() => engine.clearQueue(), [engine]);
  const closeSheet = useCallback(() => setSheet(false), []);
  const upcoming = useMemo(
    () => (sheet ? engine.upcoming(15) : []),
    // Recompute when the songs or queue change or the sheet opens.
    // eslint-disable-next-line react-hooks/exhaustive-deps
    [sheet, ta, tb, s.queue, s.shuffle, live],
  );

  const artistInfo = artist ? ARTIST_BY_NAME.get(artist) : undefined;
  const playlistInfo = playlist ? PLAYLISTS.find((p) => p.id === playlist) : undefined;
  const overlay = !!(artistInfo || playlistInfo);

  return (
    <ActionsCtx.Provider value={actions}>
      <LikesCtx.Provider value={likes}>
        <NowCtx.Provider value={track?.id ?? null}>
          <div className="shell">
            <div className="yt-hosts" aria-hidden="true">
              <div ref={hostA} />
              <div ref={hostB} />
            </div>

            <nav className="nav" aria-label="Main">
              <div className="logo">
                <Image src="/brand/wubz-mark.svg" alt="" width={32} height={32} priority unoptimized />
                WUBZ
              </div>
              {NAV.map((n) => (
                <button
                  key={n.id}
                  type="button"
                  className={tab === n.id ? "on" : ""}
                  aria-current={tab === n.id ? "page" : undefined}
                  onClick={() => goTab(n.id)}
                >
                  <NavIcon id={n.id} on={tab === n.id} />
                  {n.label}
                </button>
              ))}
            </nav>

            <main className="content" ref={scrollRef}>
              {artistInfo ? (
                <ArtistScreen key={artistInfo.name} artist={artistInfo} onBack={closeOverlay} />
              ) : (
                playlistInfo && <PlaylistScreen key={playlistInfo.id} playlist={playlistInfo} onBack={closeOverlay} />
              )}
              {/* Tabs stay mounted (hidden ones idle), so switching is instant. */}
              {NAV.map(({ id }) => (
                <Activity key={id} mode={id === shownTab && !overlay ? "visible" : "hidden"}>
                  {id === "home" ? (
                    <Home lang={lang} onLang={setLang} recents={user.recents} likes={user.likes} />
                  ) : id === "search" ? (
                    <SearchScreen />
                  ) : (
                    <LibraryScreen
                      likes={user.likes}
                      recents={user.recents}
                      queue={s.queue}
                      upNext={s.decks[live === 0 ? 1 : 0].track}
                      onDequeue={dequeue}
                      onClearQueue={clearQueue}
                    />
                  )}
                </Activity>
              ))}
            </main>

            {track && (
              <div className="mini" onClick={() => setSheet(true)}>
                <button type="button" className="mini-open" aria-label="Open player">
                  <Art track={track} />
                  <span className="mini-text">
                    <b>{track.title}</b>
                    <small>{track.artist}</small>
                  </span>
                </button>
                <Transport deck={deck} side={live} shuffle={s.shuffle} repeat={s.repeat} />
                <DeckSeek side={live} active={!sheet} />
              </div>
            )}

            <PlayerSheet
              open={sheet}
              deck={deck}
              side={live}
              from={from}
              shuffle={s.shuffle}
              repeat={s.repeat}
              upcoming={upcoming}
              onClose={closeSheet}
            />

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

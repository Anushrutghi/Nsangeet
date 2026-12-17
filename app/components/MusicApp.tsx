"use client";

import Image from "next/image";
import {
  useCallback,
  useEffect,
  useMemo,
  useRef,
  useState,
  useSyncExternalStore,
} from "react";
import {
  CATALOG,
  PLAYLISTS,
  primaryArtist,
  thumb,
  type Lang,
  type Track,
} from "../lib/catalog";
import { getEngine, type Side } from "../lib/engine";
import { useArtColor } from "../lib/useArtColor";
import { pushRecent, toggleLike, userStore } from "../lib/userdata";
import DJScreen from "./DJScreen";
import RemixScreen from "./RemixScreen";
import {
  DJNavIcon,
  HomeIcon,
  LibraryNavIcon,
  NextIcon,
  PauseIcon,
  PlayIcon,
  RemixNavIcon,
  SearchNavIcon,
} from "./icons";
import { fetchLyrics } from "./Lyrics";
import PlayerSheet, { SeekBar } from "./PlayerSheet";
import {
  ARTIST_BY_NAME,
  ArtistScreen,
  Home,
  LibraryScreen,
  PlaylistScreen,
  SearchScreen,
} from "./screens";
import { ActionsCtx, Art, LikesCtx, NowCtx, SwapArt, type Actions } from "./ui";

type Tab = "home" | "search" | "remix" | "library" | "dj";

const NAV: { id: Tab; label: string }[] = [
  { id: "home", label: "Home" },
  { id: "search", label: "Search" },
  { id: "remix", label: "Remix" },
  { id: "library", label: "Library" },
  { id: "dj", label: "DJ" },
];

function NavIcon({ id, on }: { id: Tab; on: boolean }) {
  if (id === "home") return <HomeIcon filled={on} />;
  if (id === "search") return <SearchNavIcon />;
  if (id === "library") return <LibraryNavIcon filled={on} />;
  if (id === "remix") return <RemixNavIcon />;
  return <DJNavIcon />;
}

export default function MusicApp() {
  const engine = getEngine();
  const s = useSyncExternalStore(
    engine.subscribe,
    engine.getSnapshot,
    engine.getSnapshot,
  );
  const user = useSyncExternalStore(
    userStore.subscribe,
    userStore.get,
    userStore.server,
  );
  const hostA = useRef<HTMLDivElement | null>(null);
  const hostB = useRef<HTMLDivElement | null>(null);
  const scrollRef = useRef<HTMLElement | null>(null);

  const [tab, setTab] = useState<Tab>("home");
  const [artist, setArtist] = useState<string | null>(null);
  const [playlist, setPlaylist] = useState<string | null>(null);
  // Which way the next screen slides in: +1 from the right, -1 from the left.
  const [sdir, setSdir] = useState<1 | -1>(1);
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

  const live: Side = engine.live();
  const deck = s.decks[live];
  const track = deck.track;
  const anyPlaying = s.decks[0].playing || s.decks[1].playing;
  const hue = useArtColor(track ? thumb(track) : null);
  const likes = useMemo(() => new Set(user.likes), [user.likes]);

  // Remember what actually got played.
  useEffect(() => {
    if (track && deck.playing) pushRecent(track.id);
  }, [track, deck.playing]);

  // Warm lyrics for both decks so a mix never waits on the network.
  const ta = s.decks[0].track;
  const tb = s.decks[1].track;
  useEffect(() => {
    if (ta) fetchLyrics(ta);
    if (tb) fetchLyrics(tb);
  }, [ta, tb]);

  // Scroll to top when switching screens.
  useEffect(() => {
    scrollRef.current?.scrollTo({ top: 0 });
  }, [tab, artist, playlist]);

  const actions = useMemo<Actions>(
    () => ({
      play: (list: Track[], t: Track, src: string) => {
        setFrom(src);
        engine.playFrom(list, t);
      },
      playNext: (t: Track) => engine.enqueueNext(t),
      enqueue: (t: Track) => engine.enqueue(t),
      loadDeck: (t: Track, d: 0 | 1) => {
        engine.load(d, t);
        setSdir(1);
        setTab("dj");
        setArtist(null);
        setSheet(false);
      },
      like: (id: string) => toggleLike(id),
      openArtist: (name: string) => {
        const key = ARTIST_BY_NAME.has(name) ? name : primaryArtist(name);
        if (!ARTIST_BY_NAME.has(key)) return;
        setSdir(1);
        setArtist(key);
        setPlaylist(null);
        setSheet(false);
      },
      openPlaylist: (id: string) => {
        setSdir(1);
        setPlaylist(id);
        setArtist(null);
        setSheet(false);
      },
    }),
    [engine],
  );

  const goTab = (t: Tab) => {
    const order = (x: Tab) => NAV.findIndex((n) => n.id === x);
    setSdir(artist || playlist ? -1 : order(t) >= order(tab) ? 1 : -1);
    setTab(t);
    setArtist(null);
    setPlaylist(null);
  };

  // ----- keyboard shortcuts -----
  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      const el = e.target as HTMLElement;
      if (el.tagName === "INPUT" && (el as HTMLInputElement).type !== "range") {
        if (e.key === "Escape") el.blur();
        return;
      }
      if (e.metaKey || e.ctrlKey || e.altKey) return;
      const k = e.key.toLowerCase();
      if (k === " ") {
        e.preventDefault();
        engine.toggle(engine.live());
      } else if (k === "arrowleft" && e.shiftKey)
        engine.userXf(engine.getSnapshot().xf - 0.1);
      else if (k === "arrowright" && e.shiftKey)
        engine.userXf(engine.getSnapshot().xf + 0.1);
      else if (k === "arrowright")
        engine.seek(
          engine.live(),
          engine.getSnapshot().decks[engine.live()].time + 10,
        );
      else if (k === "arrowleft")
        engine.seek(
          engine.live(),
          Math.max(0, engine.getSnapshot().decks[engine.live()].time - 10),
        );
      else if (k === "m") engine.mixNow();
      else if (k === "n") engine.next();
      else if (k === "p") engine.prev();
      else if (k === "escape") setSheet(false);
      else if (k === "/") {
        e.preventDefault();
        setTab("search");
        setArtist(null);
        setSheet(false);
        window.setTimeout(
          () => document.getElementById("app-search")?.focus(),
          50,
        );
      } else if (["1", "2", "3", "4"].includes(k))
        engine.cue(engine.live(), +k - 1, e.shiftKey);
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [engine]);

  // ----- Media Session -----
  useEffect(() => {
    if (!("mediaSession" in navigator) || !track) return;
    try {
      navigator.mediaSession.metadata = new MediaMetadata({
        title: track.title,
        artist: track.artist,
        album: "WUBZ",
        artwork: [
          { src: thumb(track, "hq"), sizes: "480x360", type: "image/jpeg" },
        ],
      });
    } catch {}
    document.title = `${track.title} · ${track.artist} — WUBZ`;
  }, [track]);
  useEffect(() => {
    if (!("mediaSession" in navigator)) return;
    const ms = navigator.mediaSession;
    try {
      ms.playbackState = anyPlaying ? "playing" : "paused";
    } catch {}
    const set = (
      a: MediaSessionAction,
      h: MediaSessionActionHandler | null,
    ) => {
      try {
        ms.setActionHandler(a, h);
      } catch {}
    };
    set("play", () => engine.play(engine.live()));
    set("pause", () => engine.pause(engine.live()));
    set("nexttrack", () => engine.next());
    set("previoustrack", () => engine.prev());
    set(
      "seekto",
      (d) => d.seekTime != null && engine.seek(engine.live(), d.seekTime),
    );
  }, [engine, anyPlaying]);

  const onSeek = useCallback(
    (t: number) => engine.seek(engine.live(), t),
    [engine],
  );
  const upcoming = useMemo(
    () => (sheet ? engine.upcoming(15) : []),
    // Recompute when the decks/queue change or the sheet opens.
    // eslint-disable-next-line react-hooks/exhaustive-deps
    [sheet, ta, tb, s.queue, s.shuffle, live],
  );

  const artistInfo = artist ? ARTIST_BY_NAME.get(artist) : undefined;
  const playlistInfo = playlist
    ? PLAYLISTS.find((p) => p.id === playlist)
    : undefined;
  const overlay = !!(artistInfo || playlistInfo);
  const otherDeck = s.decks[live === 0 ? 1 : 0].track;

  const style = { "--h": hue.h, "--s": `${hue.s}%` } as React.CSSProperties;
  // The whole app's ambience follows what's playing: language of the song,
  // or club mode while a remix is running.
  const vibe = s.remix.on || track?.remix ? "remix" : (track?.lang ?? "none");

  return (
    <ActionsCtx.Provider value={actions}>
      <LikesCtx.Provider value={likes}>
        <NowCtx.Provider value={track?.id ?? null}>
          <div
            className={`shell vibe-${vibe} ${anyPlaying ? "is-playing" : ""} ${sheet ? "sheet-up" : ""}`}
            style={{ ...style, "--dir": engine.lastDir } as React.CSSProperties}
          >
            <div className="ambience" aria-hidden="true">
              <i />
              <i />
              <i />
            </div>
            <div className="yt-hosts" aria-hidden="true">
              <div ref={hostA} />
              <div ref={hostB} />
            </div>

            <nav className="rail" aria-label="Main">
              <div className="rail-logo">
                <Image
                  src="/brand/wubz-mark.svg"
                  alt="WUBZ"
                  width={40}
                  height={40}
                  priority
                  unoptimized
                />
              </div>
              {NAV.map((n) => (
                <button
                  key={n.id}
                  type="button"
                  className={`nav-item ${tab === n.id && !overlay ? "on" : ""}`}
                  onClick={() => goTab(n.id)}
                >
                  <span className="nav-pill">
                    <NavIcon id={n.id} on={tab === n.id && !overlay} />
                  </span>
                  <span className="nav-label">{n.label}</span>
                </button>
              ))}
            </nav>

            <main className="content" ref={scrollRef}>
              {!overlay && (tab === "home" || tab === "library") && (
                <header className="appbar">
                  <div className="brand">
                    <Image
                      src="/brand/wubz-mark.svg"
                      alt=""
                      width={32}
                      height={32}
                      className="brand-mobile-logo"
                      unoptimized
                    />
                    <span
                      className={`brand-name ${tab === "home" ? "wordmark" : ""}`}
                    >
                      {tab === "home" ? "WUBZ" : "Library"}
                    </span>
                  </div>
                  <button
                    type="button"
                    className="icon-btn"
                    aria-label="Search"
                    onClick={() => goTab("search")}
                  >
                    <SearchNavIcon />
                  </button>
                </header>
              )}

              <div
                className="screen-wrap"
                key={
                  artistInfo
                    ? `a:${artistInfo.name}`
                    : playlistInfo
                      ? `p:${playlistInfo.id}`
                      : tab
                }
                style={{ "--sdir": sdir } as React.CSSProperties}
              >
                {artistInfo ? (
                  <ArtistScreen
                    artist={artistInfo}
                    onBack={() => {
                      setSdir(-1);
                      setArtist(null);
                    }}
                  />
                ) : playlistInfo ? (
                  <PlaylistScreen
                    playlist={playlistInfo}
                    onBack={() => {
                      setSdir(-1);
                      setPlaylist(null);
                    }}
                  />
                ) : tab === "remix" ? (
                  <RemixScreen s={s} likes={user.likes} />
                ) : tab === "home" ? (
                  <Home
                    lang={lang}
                    onLang={setLang}
                    recents={user.recents}
                    likes={user.likes}
                  />
                ) : tab === "search" ? (
                  <SearchScreen />
                ) : tab === "library" ? (
                  <LibraryScreen
                    likes={user.likes}
                    recents={user.recents}
                    queue={s.queue}
                    upNext={otherDeck}
                    onDequeue={(id) => engine.dequeue(id)}
                    onClearQueue={() => engine.clearQueue()}
                  />
                ) : (
                  <DJScreen s={s} />
                )}
              </div>
            </main>

            {track && (
              <div
                className="mini"
                onClick={() => setSheet(true)}
                role="button"
                aria-label="Open player"
              >
                <SeekBar
                  time={deck.time}
                  duration={deck.duration}
                  onSeek={onSeek}
                  compact
                />
                <div className="mini-row">
                  <SwapArt
                    track={track}
                    dir={engine.lastDir}
                    stackClass="mini-stack"
                  />
                  <div className="mini-text swap-text" key={`txt-${track.id}`}>
                    <b>{track.title}</b>
                    <small>{track.artist}</small>
                  </div>
                  <button
                    type="button"
                    className="icon-btn"
                    aria-label={deck.playing ? "Pause" : "Play"}
                    onClick={(e) => {
                      e.stopPropagation();
                      engine.toggle(live);
                    }}
                  >
                    {deck.playing ? (
                      <PauseIcon size={30} />
                    ) : (
                      <PlayIcon size={32} />
                    )}
                  </button>
                  <button
                    type="button"
                    className="icon-btn"
                    aria-label="Next"
                    onClick={(e) => {
                      e.stopPropagation();
                      engine.next();
                    }}
                  >
                    <NextIcon size={28} />
                  </button>
                </div>
              </div>
            )}

            <PlayerSheet
              open={sheet}
              deck={deck}
              deckLabel={live === 0 ? "A" : "B"}
              from={from}
              shuffle={s.shuffle}
              repeat={s.repeat}
              automix={s.automix}
              mixLen={s.mixLen}
              upcoming={upcoming}
              onClose={() => setSheet(false)}
              onToggle={() => engine.toggle(live)}
              onNext={() => engine.next()}
              onPrev={() => engine.prev()}
              onSeek={onSeek}
              onShuffle={() => engine.setShuffle(!s.shuffle)}
              onRepeat={() =>
                engine.setRepeat(s.repeat === "one" ? "off" : "one")
              }
              onAutomix={() => engine.setAutomix(!s.automix)}
              onOpenDJ={() => {
                setSheet(false);
                goTab("dj");
              }}
              deckSide={live}
              remixOn={s.remix.on}
              onRemix={() =>
                s.remix.on
                  ? engine.stopRemix()
                  : void engine.startRemix(CATALOG, "Everything")
              }
            />

            {(s.needsGesture || s.failed) && (
              <div
                className="gate"
                onClick={() => !s.failed && engine.play(live)}
              >
                <div className="gate-card">
                  {s.failed ? (
                    <>
                      <b>Can’t reach YouTube</b>
                      <span>
                        Songs stream from YouTube. Retrying automatically…
                      </span>
                    </>
                  ) : (
                    <>
                      {track && <Art track={track} big />}
                      <b>Tap to play</b>
                      <span>
                        {track ? `${track.title} · ${track.artist}` : "WUBZ"}
                      </span>
                    </>
                  )}
                </div>
              </div>
            )}
          </div>
        </NowCtx.Provider>
      </LikesCtx.Provider>
    </ActionsCtx.Provider>
  );
}

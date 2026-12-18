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
import {
  CATALOG,
  PLAYLISTS,
  primaryArtist,
  thumb,
  type Lang,
  type Track,
} from "../lib/catalog";
import { getEngine, useEngine, type Side } from "../lib/engine";
import { freePlayer } from "../lib/freeplayer";
import { useArtColor } from "../lib/useArtColor";
import { pushRecent, toggleLike, userStore } from "../lib/userdata";
import DJScreen from "./DJScreen";
import { FreeMini, FreeScreen, useFreeId, useFreePlaying } from "./FreeScreen";
import RemixScreen from "./RemixScreen";
import {
  DJNavIcon,
  HeadphonesIcon,
  HomeIcon,
  LibraryNavIcon,
  NextIcon,
  PauseIcon,
  PlayIcon,
  RemixNavIcon,
  SearchNavIcon,
} from "./icons";
import { fetchLyrics } from "./Lyrics";
import PlayerSheet, { DeckSeek } from "./PlayerSheet";
import {
  ARTIST_BY_NAME,
  ArtistScreen,
  Home,
  LibraryScreen,
  PlaylistScreen,
  SearchScreen,
} from "./screens";
import { ActionsCtx, LikesCtx, NowCtx, SwapArt, type Actions } from "./ui";

type Tab = "home" | "search" | "remix" | "library" | "dj" | "free";

const NAV: { id: Tab; label: string }[] = [
  { id: "home", label: "Home" },
  { id: "search", label: "Search" },
  { id: "remix", label: "Remix" },
  { id: "free", label: "BG Play" },
  { id: "library", label: "Library" },
  { id: "dj", label: "DJ" },
];

function NavIcon({ id, on }: { id: Tab; on: boolean }) {
  if (id === "home") return <HomeIcon filled={on} />;
  if (id === "search") return <SearchNavIcon />;
  if (id === "library") return <LibraryNavIcon filled={on} />;
  if (id === "remix") return <RemixNavIcon />;
  if (id === "free") return <HeadphonesIcon />;
  return <DJNavIcon />;
}

export default function MusicApp() {
  const engine = getEngine();
  const s = useEngine();
  const user = useSyncExternalStore(
    userStore.subscribe,
    userStore.get,
    userStore.server,
  );
  const freeId = useFreeId();
  const freePlaying = useFreePlaying();
  const freeOn = !!freeId;
  const hostA = useRef<HTMLDivElement | null>(null);
  const hostB = useRef<HTMLDivElement | null>(null);
  const scrollRef = useRef<HTMLElement | null>(null);

  const [tab, setTab] = useState<Tab>("home");
  // The tab bar reacts at once; the screen follows as soon as it is ready.
  const shownTab = useDeferredValue(tab);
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

  // Only one player at a time: the last one the user started wins.
  useEffect(() => {
    if (freePlaying) engine.halt();
  }, [engine, freePlaying, freeId]);
  useEffect(() => {
    if (!anyPlaying || !freePlayer.get().track) return;
    if (engine.wantsPlay()) freePlayer.close();
    else engine.halt();
  }, [engine, anyPlaying]);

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
  useLayoutEffect(() => {
    scrollRef.current?.scrollTo({ top: 0 });
  }, [shownTab, artist, playlist]);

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
    if (t === "search") window.setTimeout(() => document.getElementById("app-search")?.focus(), 60);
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
      const fp = freePlayer.get();
      if (fp.track && [" ", "n", "p", "arrowleft", "arrowright"].includes(k)) {
        e.preventDefault();
        if (k === " ") freePlayer.toggle();
        else if (k === "n") freePlayer.step(1);
        else if (k === "p") freePlayer.step(-1);
        else freePlayer.seek(fp.time + (k === "arrowright" ? 10 : -10));
        return;
      }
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
    if (freeOn || !("mediaSession" in navigator) || !track) return;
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
  }, [track, freeOn]);
  useEffect(() => {
    if (freeOn || !("mediaSession" in navigator)) return;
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
  }, [engine, anyPlaying, freeOn]);

  const dequeue = useCallback((id: string) => engine.dequeue(id), [engine]);
  const clearQueue = useCallback(() => engine.clearQueue(), [engine]);
  const closeOverlay = useCallback(() => {
    setSdir(-1);
    setArtist(null);
    setPlaylist(null);
  }, []);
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

  // Only the players take the song's colour, so changing song never restyles
  // the whole app.
  const tint = { "--h": hue.h, "--s": `${hue.s}%`, "--dir": engine.lastDir } as React.CSSProperties;

  return (
    <ActionsCtx.Provider value={actions}>
      <LikesCtx.Provider value={likes}>
        <NowCtx.Provider value={track?.id ?? null}>
          <div className={`shell ${sheet ? "sheet-up" : ""} ${s.remix.on && shownTab === "remix" && !overlay ? "party-on" : ""}`}>
            <div className="yt-hosts" aria-hidden="true">
              <div ref={hostA} />
              <div ref={hostB} />
            </div>

            <div className="logo">
              <Image src="/brand/wubz-mark.svg" alt="" width={38} height={38} priority unoptimized />
              <span className="wordmark">WUBZ</span>
            </div>
            <nav
              className="dock"
              aria-label="Main"
              style={{ "--i": NAV.findIndex((n) => n.id === tab), "--n": NAV.length } as React.CSSProperties}
            >
              <span className="dock-puck" aria-hidden="true">
                <i />
              </span>
              {NAV.map((n) => (
                <button
                  key={n.id}
                  type="button"
                  className={`nav-item ${tab === n.id ? "on" : ""}`}
                  aria-current={tab === n.id ? "page" : undefined}
                  onClick={() => goTab(n.id)}
                >
                  <span className="nav-ic">
                    <NavIcon id={n.id} on={tab === n.id} />
                  </span>
                  <span className="nav-label">{n.label}</span>
                </button>
              ))}
            </nav>

            <main className="content" ref={scrollRef}>
              {!overlay && (shownTab === "home" || shownTab === "library") && (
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
                      className={`brand-name ${shownTab === "home" ? "wordmark" : ""}`}
                    >
                      {shownTab === "home" ? "WUBZ" : "Library"}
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

              {overlay && (
                <div
                  className="screen-wrap"
                  key={artistInfo ? `a:${artistInfo.name}` : `p:${playlist}`}
                  style={{ "--sdir": sdir } as React.CSSProperties}
                >
                  {artistInfo ? (
                    <ArtistScreen artist={artistInfo} onBack={closeOverlay} />
                  ) : (
                    playlistInfo && <PlaylistScreen playlist={playlistInfo} onBack={closeOverlay} />
                  )}
                </div>
              )}
              {/* Tabs stay mounted (hidden ones idle), so switching is instant. */}
              {NAV.map(({ id }) => (
                <Activity key={id} mode={id === shownTab && !overlay ? "visible" : "hidden"}>
                  <div className="screen-wrap" style={{ "--sdir": sdir } as React.CSSProperties}>
                    {id === "remix" ? (
                      <RemixScreen likes={user.likes} />
                    ) : id === "home" ? (
                      <Home lang={lang} onLang={setLang} recents={user.recents} likes={user.likes} />
                    ) : id === "free" ? (
                      <FreeScreen />
                    ) : id === "search" ? (
                      <SearchScreen />
                    ) : id === "library" ? (
                      <LibraryScreen
                        likes={user.likes}
                        recents={user.recents}
                        queue={s.queue}
                        upNext={otherDeck}
                        onDequeue={dequeue}
                        onClearQueue={clearQueue}
                      />
                    ) : (
                      <DJScreen />
                    )}
                  </div>
                </Activity>
              ))}
            </main>

            <FreeMini />
            {track && !freeOn && (
              <div
                className="mini tint"
                style={tint}
                onClick={() => setSheet(true)}
                role="button"
                aria-label="Open player"
              >
                <DeckSeek side={live} active={!sheet} compact />
                <div className="mini-row">
                  <SwapArt
                    track={track}
                    dir={engine.lastDir}
                    stackClass="mini-stack"
                    className={deck.playing ? "playing" : ""}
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
              hue={hue}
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

            {s.failed && !freeOn && (
              <div className="notice" role="status">
                Can’t reach YouTube. Retrying… BG Play songs still work.
              </div>
            )}
          </div>
        </NowCtx.Provider>
      </LikesCtx.Provider>
    </ActionsCtx.Provider>
  );
}

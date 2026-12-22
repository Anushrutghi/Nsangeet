"use client";

import { memo, useContext, useDeferredValue, useMemo, useState, useSyncExternalStore } from "react";
import { createPortal } from "react-dom";
import {
  CATALOG,
  HITS,
  NEPAL_HITS,
  PLAYLISTS,
  TRACK_BY_ID,
  plays,
  primaryArtist,
  thumb,
  type Playlist,
  type Track,
} from "../lib/catalog";
import {
  BackIcon,
  CloseIcon,
  PlayIcon,
  SearchNavIcon,
  ShuffleIcon,
  ThemeIcon,
} from "./icons";
import { THEMES, setTheme, themeStore } from "../lib/theme";
import { Art, NowCtx, SectionHead, TrackCard, TrackRow, useActions } from "./ui";

// ---------- helpers ----------

function seeded(list: Track[], seed: number) {
  // Deterministic shuffle so server and client render the same order.
  const out = [...list];
  let s = seed;
  for (let i = out.length - 1; i > 0; i--) {
    s = (Math.imul(s ^ (s >>> 15), 2246822507) + 0x9e3779b9) >>> 0;
    const j = s % (i + 1);
    [out[i], out[j]] = [out[j], out[i]];
  }
  return out;
}

export type ArtistInfo = { name: string; tracks: Track[] };

export const ARTISTS: ArtistInfo[] = (() => {
  const map = new Map<string, Track[]>();
  for (const t of CATALOG) {
    const a = primaryArtist(t.artist);
    map.set(a, [...(map.get(a) ?? []), t]);
  }
  return [...map.entries()]
    .map(([name, tracks]) => ({ name, tracks }))
    .sort(
      (a, b) =>
        b.tracks.length - a.tracks.length || a.name.localeCompare(b.name),
    );
})();

export const ARTIST_BY_NAME = new Map(ARTISTS.map((a) => [a.name, a]));

function Carousel({
  title,
  tracks,
  from,
}: {
  title: string;
  tracks: Track[];
  from: string;
}) {
  if (!tracks.length) return null;
  return (
    <section className="section">
      <SectionHead title={title} />
      <div className="carousel">
        {tracks.map((t) => (
          <TrackCard key={t.id} track={t} list={tracks} from={from} />
        ))}
      </div>
    </section>
  );
}

function ArtistStrip({ artists }: { artists: ArtistInfo[] }) {
  const a = useActions();
  return (
    <section className="section">
      <SectionHead title="Artists" />
      <div className="carousel artists">
        {artists.map((ar) => (
          <button
            key={ar.name}
            type="button"
            className="artist"
            onClick={() => a.openArtist(ar.name)}
          >
            <span className="artist-pic">
              {/* eslint-disable-next-line @next/next/no-img-element */}
              <img src={thumb(ar.tracks[0])} alt="" loading="lazy" />
            </span>
            <span className="artist-name">{ar.name}</span>
            <span className="artist-sub">{ar.tracks.length} songs</span>
          </button>
        ))}
      </div>
    </section>
  );
}

function Mosaic({ tracks }: { tracks: Track[] }) {
  const four = tracks.slice(0, 4);
  return (
    <span className="mosaic">
      {four.map((t) => (
        // eslint-disable-next-line @next/next/no-img-element
        <img key={t.id} src={thumb(t)} alt="" loading="lazy" />
      ))}
    </span>
  );
}

function PlaylistStrip() {
  const a = useActions();
  if (!PLAYLISTS.length) return null;
  return (
    <section className="section">
      <SectionHead title="Your playlists" />
      <div className="carousel">
        {PLAYLISTS.map((p) => (
          <button
            key={p.id}
            type="button"
            className="card"
            onClick={() => a.openPlaylist(p.id)}
          >
            <span className="card-art">
              <Mosaic tracks={p.tracks} />
            </span>
            <span className="card-title">{p.name}</span>
            <span className="card-sub">Playlist · {p.tracks.length} songs</span>
          </button>
        ))}
      </div>
    </section>
  );
}

export const PlaylistScreen = memo(function PlaylistScreen({
  playlist,
  onBack,
}: {
  playlist: Playlist;
  onBack: () => void;
}) {
  const a = useActions();
  const t = playlist.tracks;
  return (
    <div className="screen artist-page">
      <div className="playlist-hero">
        <button
          type="button"
          className="icon-btn back"
          aria-label="Back"
          onClick={onBack}
        >
          <BackIcon />
        </button>
        <span className="playlist-cover">
          <Mosaic tracks={t} />
        </span>
        <div>
          <span className="section-sub">Playlist · from Spotify</span>
          <h1>{playlist.name}</h1>
          <span className="playlist-meta">
            {playlist.owner} · {t.length} songs
          </span>
        </div>
      </div>
      <div className="play-row">
        <button
          type="button"
          className="pill primary"
          onClick={() => t[0] && a.play(t, t[0], playlist.name)}
        >
          <PlayIcon size={20} /> Play
        </button>
        <button
          type="button"
          className="pill"
          onClick={() => {
            const mix = seeded(t, Date.now() % 100000);
            if (mix[0]) a.play(mix, mix[0], playlist.name);
          }}
        >
          <ShuffleIcon size={18} /> Shuffle
        </button>
      </div>
      <div className="list">
        {t.map((tr, i) => (
          <TrackRow
            key={tr.id}
            track={tr}
            list={t}
            from={playlist.name}
            index={i + 1}
          />
        ))}
      </div>
    </div>
  );
});

// ---------- Home ----------

const DISCOVER = seeded(CATALOG, 99).slice(0, 24);

/** One place in the all-time chart. */
function Hit({ track, rank, big = false }: { track: Track; rank: number; big?: boolean }) {
  const a = useActions();
  const now = useContext(NowCtx) === track.id;
  return (
    <button
      type="button"
      className={`${big ? "top-hit" : "hit"} ${now ? "now" : ""}`}
      onClick={() => a.play(HITS, track, "All-time hits")}
    >
      {big && <Art track={track} big />}
      <b className="rank">{rank}</b>
      {!big && <Art track={track} />}
      <span className="hit-text">
        <span className="row-title">{track.title}</span>
        <span className="row-sub">{track.artist}</span>
      </span>
      <small className="plays">{plays(track)}</small>
    </button>
  );
}

function AllTimeHits() {
  const a = useActions();
  const [all, setAll] = useState(false);
  return (
    <section>
      <header className="hits-head">
        <div>
          <h1>All-time hits</h1>
          <p>The 100 most played songs on WUBZ, ranked by YouTube views.</p>
        </div>
        <div className="play-row">
          <button type="button" className="pill primary" onClick={() => a.play(HITS, HITS[0], "All-time hits")}>
            <PlayIcon size={20} /> Play
          </button>
          <button
            type="button"
            className="pill"
            onClick={() => {
              const mix = seeded(HITS, Date.now() % 100000);
              a.play(mix, mix[0], "All-time hits");
            }}
          >
            <ShuffleIcon size={18} /> Shuffle
          </button>
        </div>
      </header>
      <div className="top-hits">
        {HITS.slice(0, 3).map((t, i) => (
          <Hit key={t.id} track={t} rank={i + 1} big />
        ))}
      </div>
      <div className="hits">
        {HITS.slice(3, all ? 100 : 15).map((t, i) => (
          <Hit key={t.id} track={t} rank={i + 4} />
        ))}
      </div>
      <button type="button" className="pill hits-more" aria-expanded={all} onClick={() => setAll(!all)}>
        {all ? "Show less" : "Show all 100"}
      </button>
    </section>
  );
}

export const Home = memo(function Home({ recents, likes }: { recents: string[]; likes: string[] }) {
  const [q, setQ] = useState("");
  const dq = useDeferredValue(q.trim());
  const [themes, setThemes] = useState(false);
  const tracks = (ids: string[]) =>
    ids
      .map((id) => TRACK_BY_ID.get(id))
      .filter((t): t is Track => !!t)
      .slice(0, 20);

  return (
    <div className="screen home">
      <div className="home-top">
        <label className="searchbar">
          <SearchNavIcon />
          <input
            id="app-search"
            type="search"
            placeholder="Search songs and artists"
            value={q}
            onChange={(e) => setQ(e.target.value)}
            autoComplete="off"
          />
          {q && (
            <button type="button" className="icon-btn" aria-label="Clear" onClick={() => setQ("")}>
              <CloseIcon size={20} />
            </button>
          )}
        </label>
        <button type="button" className="icon-btn" aria-label="Theme" onClick={() => setThemes(true)}>
          <ThemeIcon />
        </button>
      </div>
      {themes && <ThemeMenu onClose={() => setThemes(false)} />}
      {dq ? (
        <Results q={dq} />
      ) : (
        <>
          <AllTimeHits />
          <Carousel title="Listen again" tracks={tracks(recents)} from="Listen again" />
          <PlaylistStrip />
          <Carousel title="Biggest in Nepal" tracks={NEPAL_HITS} from="Biggest in Nepal" />
          <ArtistStrip artists={ARTISTS.slice(0, 18)} />
          <Carousel title="Your likes" tracks={tracks(likes)} from="Liked songs" />
          <Carousel title="Discover" tracks={DISCOVER} from="Discover" />
        </>
      )}
    </div>
  );
});

// ---------- Search (on Home) ----------

const plain = (s: string) =>
  s
    .toLowerCase()
    .normalize("NFD")
    .replace(/[\u0300-\u036f]/g, "");
const TEXT = CATALOG.map((t) => [plain(`${t.title} ${t.artist}`), t] as const);

function Results({ q }: { q: string }) {
  const a = useActions();
  const words = plain(q).split(/\s+/).filter(Boolean);
  const results = TEXT.filter(([text]) => words.every((w) => text.includes(w))).map(([, t]) => t);
  const artists = ARTISTS.filter((ar) => words.every((w) => plain(ar.name).includes(w))).slice(0, 8);
  return (
    <>
      {artists.length > 0 && (
        <div className="chips artist-chips">
          {artists.map((ar) => (
            <button key={ar.name} type="button" className="chip artist-chip" onClick={() => a.openArtist(ar.name)}>
              {/* eslint-disable-next-line @next/next/no-img-element */}
              <img src={thumb(ar.tracks[0])} alt="" />
              {ar.name}
            </button>
          ))}
        </div>
      )}
      <div className="list">
        {results.length === 0 && <div className="empty">No results for “{q}”</div>}
        {results.map((t) => (
          <TrackRow key={t.id} track={t} list={results} from={`Search “${q}”`} />
        ))}
      </div>
    </>
  );
}

function ThemeMenu({ onClose }: { onClose: () => void }) {
  const theme = useSyncExternalStore(themeStore.subscribe, themeStore.get, themeStore.server);
  return createPortal(
    <>
      <div className="menu-scrim" onClick={onClose} />
      <div className="menu glass" role="menu" aria-label="Theme">
        <h2>Theme</h2>
        {THEMES.map((t) => (
          <button key={t.id} type="button" role="menuitemradio" aria-checked={theme === t.id} onClick={() => setTheme(t.id)}>
            <i className={`swatch ${t.id}`} /> {t.label}
          </button>
        ))}
      </div>
    </>,
    document.querySelector(".shell")!,
  );
}

// ---------- Library ----------

export const LibraryScreen = memo(function LibraryScreen({
  likes,
  recents,
  queue,
  upNext,
  onDequeue,
  onClearQueue,
}: {
  likes: string[];
  recents: string[];
  queue: Track[];
  upNext: Track | null;
  onDequeue: (id: string) => void;
  onClearQueue: () => void;
}) {
  const [tab, setTab] = useState<"liked" | "recent" | "queue">("liked");
  const a = useActions();
  const liked = useMemo(
    () => likes.map((id) => TRACK_BY_ID.get(id)).filter((t): t is Track => !!t),
    [likes],
  );
  const recent = useMemo(
    () =>
      recents.map((id) => TRACK_BY_ID.get(id)).filter((t): t is Track => !!t),
    [recents],
  );
  const list = tab === "liked" ? liked : tab === "recent" ? recent : queue;

  return (
    <div className="screen library">
      <PlaylistStrip />
      <div className="chips">
        <button
          type="button"
          className={`chip ${tab === "liked" ? "on" : ""}`}
          onClick={() => setTab("liked")}
        >
          Liked · {liked.length}
        </button>
        <button
          type="button"
          className={`chip ${tab === "recent" ? "on" : ""}`}
          onClick={() => setTab("recent")}
        >
          Recently played
        </button>
        <button
          type="button"
          className={`chip ${tab === "queue" ? "on" : ""}`}
          onClick={() => setTab("queue")}
        >
          Queue · {queue.length}
        </button>
      </div>

      {tab !== "queue" && list.length > 0 && (
        <div className="play-row">
          <button
            type="button"
            className="pill primary"
            onClick={() =>
              a.play(
                list,
                list[0],
                tab === "liked" ? "Liked songs" : "Recently played",
              )
            }
          >
            <PlayIcon size={20} /> Play
          </button>
          <button
            type="button"
            className="pill"
            onClick={() => {
              const mix = seeded(list, Date.now() % 100000);
              a.play(
                mix,
                mix[0],
                tab === "liked" ? "Liked songs" : "Recently played",
              );
            }}
          >
            <ShuffleIcon size={18} /> Shuffle
          </button>
        </div>
      )}

      {tab === "queue" && (
        <div className="queue-head">
          <span>
            {upNext ? (
              <>
                Next: <b>{upNext.title}</b>
              </>
            ) : (
              "Plays on from your current list"
            )}
          </span>
          {queue.length > 0 && (
            <button type="button" className="text-btn" onClick={onClearQueue}>
              Clear
            </button>
          )}
        </div>
      )}

      <div className="list">
        {list.length === 0 && (
          <div className="empty">
            {tab === "liked"
              ? "Tap ♥ on any song to save it here."
              : tab === "recent"
                ? "Songs you play show up here."
                : "Queue is empty — use “Play next” or “Add to queue” from any song’s ⋮ menu."}
          </div>
        )}
        {list.map((t, i) => (
          <TrackRow
            key={t.id}
            track={t}
            list={list}
            from={
              tab === "liked"
                ? "Liked songs"
                : tab === "recent"
                  ? "Recently played"
                  : "Queue"
            }
            index={tab === "queue" ? i + 1 : undefined}
            extra={
              tab === "queue" ? (
                <button
                  type="button"
                  className="icon-btn"
                  aria-label="Remove from queue"
                  onClick={() => onDequeue(t.id)}
                >
                  <CloseIcon size={18} />
                </button>
              ) : undefined
            }
          />
        ))}
      </div>
    </div>
  );
});

// ---------- Artist page ----------

export const ArtistScreen = memo(function ArtistScreen({
  artist,
  onBack,
}: {
  artist: ArtistInfo;
  onBack: () => void;
}) {
  const a = useActions();
  const from = artist.name;
  return (
    <div className="screen artist-page">
      <div className="artist-hero">
        {/* eslint-disable-next-line @next/next/no-img-element */}
        <img src={thumb(artist.tracks[0])} alt="" />
        <button
          type="button"
          className="icon-btn back"
          aria-label="Back"
          onClick={onBack}
        >
          <BackIcon />
        </button>
        <div className="artist-hero-text">
          <h1>{artist.name}</h1>
          <span>
            {artist.tracks.length} songs
          </span>
        </div>
      </div>
      <div className="play-row">
        <button
          type="button"
          className="pill primary"
          onClick={() => a.play(artist.tracks, artist.tracks[0], from)}
        >
          <PlayIcon size={20} /> Play
        </button>
        <button
          type="button"
          className="pill"
          onClick={() => {
            const mix = seeded(artist.tracks, Date.now() % 100000);
            a.play(mix, mix[0], from);
          }}
        >
          <ShuffleIcon size={18} /> Shuffle
        </button>
      </div>
      <div className="list">
        {artist.tracks.map((t, i) => (
          <TrackRow
            key={t.id}
            track={t}
            list={artist.tracks}
            from={from}
            index={i + 1}
          />
        ))}
      </div>
    </div>
  );
});

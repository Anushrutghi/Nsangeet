"use client";

import { memo, useContext, useDeferredValue, useMemo, useRef, useState } from "react";
import {
  CATALOG,
  LANGS,
  PLAYLISTS,
  TRACK_BY_ID,
  primaryArtist,
  thumb,
  type Lang,
  type Playlist,
  type Track,
} from "../lib/catalog";
import {
  BackIcon,
  CloseIcon,
  PlayIcon,
  SearchNavIcon,
  ShuffleIcon,
} from "./icons";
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

function interleave(...lists: Track[][]) {
  const out: Track[] = [];
  const n = Math.max(...lists.map((l) => l.length));
  for (let i = 0; i < n; i++) for (const l of lists) if (l[i]) out.push(l[i]);
  return out;
}

const BY_LANG: Record<Lang, Track[]> = {
  ne: CATALOG.filter((t) => t.lang === "ne"),
  hi: CATALOG.filter((t) => t.lang === "hi"),
  en: CATALOG.filter((t) => t.lang === "en"),
};

export type ArtistInfo = { name: string; tracks: Track[]; lang: Lang };

export const ARTISTS: ArtistInfo[] = (() => {
  const map = new Map<string, Track[]>();
  for (const t of CATALOG) {
    const a = primaryArtist(t.artist);
    map.set(a, [...(map.get(a) ?? []), t]);
  }
  return [...map.entries()]
    .map(([name, tracks]) => ({ name, tracks, lang: tracks[0].lang }))
    .sort(
      (a, b) =>
        b.tracks.length - a.tracks.length || a.name.localeCompare(b.name),
    );
})();

export const ARTIST_BY_NAME = new Map(ARTISTS.map((a) => [a.name, a]));

function Carousel({
  title,
  sub,
  tracks,
  from,
}: {
  title: string;
  sub?: string;
  tracks: Track[];
  from: string;
}) {
  if (!tracks.length) return null;
  return (
    <section className="section">
      <SectionHead title={title} sub={sub} />
      <div className="carousel">
        {tracks.map((t) => (
          <TrackCard key={t.id} track={t} list={tracks} from={from} />
        ))}
      </div>
    </section>
  );
}

/** One song each from the first few artists, so the cover deck has variety. */
function headliners(lang: Lang, n: number) {
  const seen = new Set<string>();
  return BY_LANG[lang]
    .filter((t) => {
      const who = primaryArtist(t.artist);
      return !seen.has(who) && !!seen.add(who);
    })
    .slice(0, n);
}

/** Swipeable deck of covers. Tap a side cover to bring it forward. */
function CoverDeck({ tracks }: { tracks: Track[] }) {
  const a = useActions();
  const now = useContext(NowCtx);
  const [i, setI] = useState(0);
  const [dir, setDir] = useState<1 | -1>(1);
  const from = useRef<number | null>(null);
  const swiped = useRef(false);
  const n = tracks.length;
  const half = Math.floor(n / 2);
  const mid = tracks[i];
  const go = (by: number) => {
    setDir(by < 0 ? -1 : 1);
    setI((v) => (v + by + n) % n);
  };
  return (
    <section className="cover-deck" aria-label="Featured songs">
      <div
        className="covers"
        onPointerDown={(e) => {
          from.current = e.clientX;
          swiped.current = false;
        }}
        onPointerUp={(e) => {
          const dx = from.current == null ? 0 : e.clientX - from.current;
          from.current = null;
          if (Math.abs(dx) < 36) return;
          swiped.current = true;
          go(dx < 0 ? 1 : -1);
        }}
        onPointerCancel={() => {
          from.current = null;
        }}
      >
        {tracks.map((t, k) => {
          const o = ((k - i + n + half) % n) - half;
          const far = Math.abs(o);
          return (
            <button
              key={t.id}
              type="button"
              className="cover"
              style={{ "--o": o, "--far": far, zIndex: 10 - far } as React.CSSProperties}
              aria-label={o === 0 ? `Play ${t.title}` : `Show ${t.title}`}
              tabIndex={far > 1 ? -1 : 0}
              onClick={() => {
                if (swiped.current) swiped.current = false;
                else if (o === 0) a.play(tracks, t, "Featured");
                else go(o);
              }}
            >
              <Art track={t} big />
            </button>
          );
        })}
      </div>
      <div className="cover-meta" key={mid.id} style={{ "--dir": dir } as React.CSSProperties}>
        <h1>{mid.title}</h1>
        <p>{mid.artist}</p>
      </div>
      <button type="button" className="pill primary" onClick={() => a.play(tracks, mid, "Featured")}>
        <PlayIcon size={22} /> {now === mid.id ? "Play again" : "Play"}
      </button>
    </section>
  );
}

function ArtistStrip({ artists }: { artists: ArtistInfo[] }) {
  const a = useActions();
  return (
    <section className="section">
      <SectionHead title="Artists" sub="Tap to open" />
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
      <SectionHead title="Your playlists" sub="Imported from Spotify" />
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

export function LangChips({
  value,
  onChange,
}: {
  value: Lang | "all";
  onChange: (l: Lang | "all") => void;
}) {
  return (
    <div className="chips">
      {LANGS.map((l) => (
        <button
          key={l.id}
          type="button"
          className={`chip ${value === l.id ? "on" : ""}`}
          onClick={() => onChange(l.id)}
        >
          {l.id === "all" ? "All" : l.native}
        </button>
      ))}
    </div>
  );
}

// ---------- Home ----------

export const Home = memo(function Home({
  lang,
  onLang,
  recents,
  likes,
}: {
  lang: Lang | "all";
  onLang: (l: Lang | "all") => void;
  recents: string[];
  likes: string[];
}) {
  const featured = useMemo(
    () =>
      lang === "all"
        ? interleave(headliners("ne", 3), headliners("hi", 2), headliners("en", 2))
        : headliners(lang, 7),
    [lang],
  );
  const quick = useMemo(() => {
    const src =
      lang === "all"
        ? interleave(
            seeded(BY_LANG.ne, 7),
            seeded(BY_LANG.hi, 11),
            seeded(BY_LANG.en, 13),
          )
        : seeded(BY_LANG[lang], 17);
    return src.slice(0, 20);
  }, [lang]);

  const recentTracks = useMemo(
    () =>
      recents
        .map((id) => TRACK_BY_ID.get(id))
        .filter((t): t is Track => !!t && (lang === "all" || t.lang === lang))
        .slice(0, 20),
    [recents, lang],
  );
  const likedTracks = useMemo(
    () =>
      likes
        .map((id) => TRACK_BY_ID.get(id))
        .filter((t): t is Track => !!t)
        .slice(0, 20),
    [likes],
  );

  const artists = useMemo(
    () => ARTISTS.filter((a) => lang === "all" || a.lang === lang).slice(0, 18),
    [lang],
  );

  // Per-artist mixes for a single language; per-language charts for "All".
  const rails = useMemo(() => {
    if (lang === "all")
      return [
        {
          title: "नेपाली Top Hits",
          sub: "Nepali",
          tracks: BY_LANG.ne.slice(0, 24),
        },
        {
          title: "Bollywood Hits",
          sub: "हिन्दी",
          tracks: BY_LANG.hi.slice(0, 24),
        },
        {
          title: "Global Hits",
          sub: "English",
          tracks: BY_LANG.en.slice(0, 24),
        },
        {
          title: "Fresh finds",
          sub: "Deeper cuts",
          tracks: seeded(CATALOG, 99).slice(0, 24),
        },
      ];
    return artists
      .slice(0, 6)
      .map((a) => ({ title: a.name, sub: "Artist mix", tracks: a.tracks }));
  }, [lang, artists]);

  return (
    <div className="screen home">
      <LangChips value={lang} onChange={onLang} />

      <div className="lang-swap" key={lang}>
        <CoverDeck tracks={featured} />
        {recentTracks.length > 0 && (
          <Carousel
            title="Listen again"
            sub="Recently played"
            tracks={recentTracks}
            from="Listen again"
          />
        )}

        <section className="section">
          <SectionHead title="Quick picks" sub="Start a mix" />
          <div className="quick-grid">
            {quick.map((t) => (
              <TrackRow key={t.id} track={t} list={quick} from="Quick picks" />
            ))}
          </div>
        </section>

        {lang === "all" && <PlaylistStrip />}

        {rails.slice(0, 2).map((r) => (
          <Carousel
            key={r.title}
            title={r.title}
            sub={r.sub}
            tracks={r.tracks}
            from={r.title}
          />
        ))}

        <ArtistStrip artists={artists} />

        {likedTracks.length > 0 && (
          <Carousel
            title="Your likes"
            sub="Liked songs"
            tracks={likedTracks}
            from="Liked songs"
          />
        )}

        {rails.slice(2).map((r) => (
          <Carousel
            key={r.title}
            title={r.title}
            sub={r.sub}
            tracks={r.tracks}
            from={r.title}
          />
        ))}
      </div>
    </div>
  );
});

// ---------- Search ----------

export const SearchScreen = memo(function SearchScreen() {
  const [q, setQ] = useState("");
  const [lang, setLang] = useState<Lang | "all">("all");
  const dq = useDeferredValue(q);
  const a = useActions();

  const results = useMemo(() => {
    const s = dq.trim().toLowerCase();
    if (!s) return [];
    return CATALOG.filter(
      (t) =>
        (lang === "all" || t.lang === lang) &&
        (t.title.toLowerCase().includes(s) ||
          t.artist.toLowerCase().includes(s)),
    );
  }, [dq, lang]);

  const artistHits = useMemo(() => {
    const s = dq.trim().toLowerCase();
    if (!s) return [];
    return ARTISTS.filter((ar) => ar.name.toLowerCase().includes(s)).slice(
      0,
      8,
    );
  }, [dq]);

  return (
    <div className="screen search">
      <label className="searchbar">
        <SearchNavIcon />
        <input
          id="app-search"
          type="search"
          placeholder="Songs, artists…"
          value={q}
          onChange={(e) => setQ(e.target.value)}
          autoComplete="off"
        />
        {q && (
          <button
            type="button"
            className="icon-btn"
            aria-label="Clear"
            onClick={() => setQ("")}
          >
            <CloseIcon size={20} />
          </button>
        )}
      </label>
      <LangChips value={lang} onChange={setLang} />

      {!dq.trim() && (
        <section className="section">
          <SectionHead title="Browse" sub="Moods & languages" />
          <div className="browse-grid">
            {(
              [
                ["नेपाली", "ne", "#c0392b"],
                ["हिन्दी", "hi", "#d68910"],
                ["English", "en", "#2e86c1"],
              ] as const
            ).map(([label, l, c]) => (
              <button
                key={l}
                type="button"
                className="browse-tile"
                style={{ background: c }}
                onClick={() => {
                  const list = BY_LANG[l];
                  a.play(list, list[0], `${label} hits`);
                }}
              >
                <b>{label}</b>
                <small>{BY_LANG[l].length} songs · Play all</small>
              </button>
            ))}
            <button
              type="button"
              className="browse-tile"
              style={{ background: "#7d3c98" }}
              onClick={() => {
                const mix = seeded(CATALOG, Date.now() % 100000);
                a.play(mix, mix[0], "Shuffle all");
              }}
            >
              <b>Shuffle all</b>
              <small>{CATALOG.length} songs</small>
            </button>
          </div>
        </section>
      )}

      {artistHits.length > 0 && (
        <div className="chips artist-chips">
          {artistHits.map((ar) => (
            <button
              key={ar.name}
              type="button"
              className="chip artist-chip"
              onClick={() => a.openArtist(ar.name)}
            >
              {/* eslint-disable-next-line @next/next/no-img-element */}
              <img src={thumb(ar.tracks[0])} alt="" />
              {ar.name}
            </button>
          ))}
        </div>
      )}

      {dq.trim() && (
        <div className="list">
          {results.length === 0 && (
            <div className="empty">No results for “{dq}”</div>
          )}
          {results.map((t) => (
            <TrackRow
              key={t.id}
              track={t}
              list={results}
              from={`Search “${dq}”`}
            />
          ))}
        </div>
      )}
    </div>
  );
});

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
                Next on the other deck: <b>{upNext.title}</b>
              </>
            ) : (
              "AutoMix keeps playing from your current list"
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
        <img src={thumb(artist.tracks[0], "hq")} alt="" />
        <div className="artist-hero-fade" />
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
            {artist.tracks.length} songs ·{" "}
            {LANGS.find((l) => l.id === artist.lang)?.native}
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

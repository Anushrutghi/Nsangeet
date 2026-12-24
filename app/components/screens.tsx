"use client";

import { memo, useContext, useEffect, useMemo, useState, useSyncExternalStore } from "react";
import {
  ARTISTS,
  CATALOG,
  HITS,
  NEPAL_HITS,
  PLAYLISTS,
  REMIXES,
  TRACK_BY_ID,
  plays,
  thumb,
  type ArtistInfo,
  type Track,
} from "../lib/catalog";
import { getEngine } from "../lib/engine";
import { go } from "../lib/nav";
import { madeForYou, radio } from "../lib/similar";
import { createPlaylist, deletePlaylist, editPlaylist, toggleLike, tracksOf, userStore, type Playlist, type UserData } from "../lib/userdata";
import { BackIcon, ClockIcon, HeartIcon, ImportIcon, PlayIcon, PlusIcon, RadioIcon, SearchNavIcon, SettingsIcon, ShareIcon, TrashIcon } from "./icons";
import { loadShelves, type Shelf } from "../lib/shelves";
import { rowsOf, updateFromSpotify } from "../lib/importer";
import { ImportMissing, ImportProgress, PendingRow } from "./ImportStatus";
import { Art, Dialog, NameForm, NowCtx, PlayRow, SectionHead, TrackCard, TrackRow, seeded, share, toast, useActions } from "./ui";
import { SortableRows } from "./Sortable";

// ---------- shared pieces ----------

function Carousel({ title, tracks, from = title }: { title: string; tracks: Track[]; from?: string }) {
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

function ArtistStrip({ artists, title = "Artists" }: { artists: ArtistInfo[]; title?: string }) {
  const a = useActions();
  return (
    <section className="section">
      <SectionHead title={title} />
      <div className="carousel artists">
        {artists.map((ar) => (
          <button key={ar.name} type="button" className="artist" onClick={() => a.openArtist(ar.name)}>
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

export function Mosaic({ tracks }: { tracks: Track[] }) {
  return (
    <span className="mosaic">
      {tracks.slice(0, 4).map((t) => (
        // eslint-disable-next-line @next/next/no-img-element
        <img key={t.id} src={thumb(t)} alt="" loading="lazy" />
      ))}
    </span>
  );
}

/** Your own playlists, then the ones that come with WUBZ. */
export type AnyList = { id: string; name: string; note: string; tracks: Track[]; mine?: Playlist };
export const allLists = (mine: Playlist[]): AnyList[] => [
  ...mine.map((p) => ({ id: p.id, name: p.name, note: p.from === "spotify" ? "From Spotify" : "Playlist", tracks: tracksOf(p.trackIds), mine: p })),
  ...PLAYLISTS.map((p) => ({ id: p.id, name: p.name, note: `By ${p.owner}`, tracks: p.tracks })),
];

export function ListCard({ list }: { list: AnyList }) {
  const a = useActions();
  return (
    <button type="button" className="card" onClick={() => a.openPlaylist(list.id)}>
      <span className="card-art">
        <Mosaic tracks={list.tracks} />
      </span>
      <span className="card-title">{list.name}</span>
      <span className="card-sub">
        {list.note} · {list.tracks.length} songs
      </span>
    </button>
  );
}

export const Back = ({ to = "/library" }: { to?: string }) => (
  <button type="button" className="icon-btn back" aria-label="Back" onClick={() => (history.length > 1 ? history.back() : go(to))}>
    <BackIcon />
  </button>
);

// ---------- Home ----------

/** One place in the all-time chart. */
function Hit({ track, rank }: { track: Track; rank: number }) {
  const a = useActions();
  const now = useContext(NowCtx) === track.id;
  return (
    <button type="button" className={`hit ${now ? "now" : ""}`} onClick={() => a.play(HITS, track, "All-time hits")}>
      <b className="rank">{rank}</b>
      <Art track={track} />
      <span className="hit-text">
        <span className="row-title">{track.title}</span>
        <span className="row-sub">{track.artist}</span>
      </span>
      <small className="plays">{plays(track)}</small>
    </button>
  );
}

function Chart() {
  const [all, setAll] = useState(false);
  return (
    <section className="section">
      <SectionHead title="All-time hits">
        <small>Ranked by YouTube views</small>
      </SectionHead>
      <div className="hits">
        {HITS.slice(0, all ? 100 : 12).map((t, i) => (
          <Hit key={t.id} track={t} rank={i + 1} />
        ))}
      </div>
      <button type="button" className="pill hits-more" aria-expanded={all} onClick={() => setAll(!all)}>
        {all ? "Show less" : "Show all 100"}
      </button>
    </section>
  );
}

function Hero() {
  const top = HITS[0];
  return (
    <section className="hero">
      {/* eslint-disable-next-line @next/next/no-img-element */}
      <img src={`https://i.ytimg.com/vi/${top.videoIds[0]}/maxresdefault.jpg`} alt="" fetchPriority="high" />
      <div>
        <h1>All-time hits</h1>
        <p>
          The 100 most played songs on WUBZ. Number one is {top.title}, with {plays(top)}.
        </p>
        <PlayRow tracks={HITS} from="All-time hits" />
      </div>
    </section>
  );
}

function Tile({ icon, label, onClick }: { icon: React.ReactNode; label: string; onClick: () => void }) {
  return (
    <button type="button" className="tile" onClick={onClick}>
      <span className="tile-ic">{icon}</span>
      <b>{label}</b>
    </button>
  );
}

const greeting = () => {
  const h = new Date().getHours();
  return h < 5 ? "Good night" : h < 12 ? "Good morning" : h < 18 ? "Good afternoon" : "Good evening";
};
const never = () => () => {};

export const Home = memo(function Home({ user }: { user: UserData }) {
  const a = useActions();
  const hello = useSyncExternalStore(never, greeting, () => "Welcome");
  const recent = useMemo(() => tracksOf(user.recents).slice(0, 20), [user.recents]);
  const mine = useMemo(() => madeForYou(tracksOf([...user.likes, ...user.recents])), [user.likes, user.recents]);
  const lists = allLists(user.playlists);
  return (
    <div className="screen home">
      <div className="home-top">
        <h2>
          {hello}
          {user.settings.name && `, ${user.settings.name}`}
        </h2>
        <button type="button" className="icon-btn" aria-label="Settings" onClick={() => go("/settings")}>
          <SettingsIcon />
        </button>
      </div>
      <button type="button" className="searchbar" onClick={() => go("/search")}>
        <SearchNavIcon /> Search songs, artists or paste a link
      </button>
      <Hero />
      <div className="tiles">
        <Tile icon={<HeartIcon filled />} label="Liked songs" onClick={() => go("/liked")} />
        <Tile icon={<ClockIcon />} label="History" onClick={() => go("/history")} />
        <Tile icon={<ImportIcon />} label="Import playlist" onClick={() => go("/import/spotify")} />
        {lists.slice(0, 3).map((p) => (
          <Tile key={p.id} icon={<Mosaic tracks={p.tracks} />} label={p.name} onClick={() => a.openPlaylist(p.id)} />
        ))}
      </div>
      <Carousel title="Continue listening" tracks={recent} />
      <Carousel title="Made for you" tracks={mine} />
      <Chart />
      <Carousel title="Biggest in Nepal" tracks={NEPAL_HITS} />
      <ArtistStrip artists={ARTISTS.slice(0, 18)} />
    </div>
  );
});

// ---------- Discover ----------

const biggest = (lang: string, n = 30) =>
  CATALOG.filter((t) => t.lang === lang)
    .sort((a, b) => (b.views ?? 0) - (a.views ?? 0))
    .slice(0, n);
const HINDI = biggest("hi");
const GLOBAL = HITS.filter((t) => t.lang !== "hi" && t.lang !== "ne").slice(0, 30);
// Least played songs by artists who have at least one big hit.
const GEMS = ARTISTS.filter((ar) => ar.tracks.length > 3 && ar.tracks.some((t) => (t.views ?? 0) > 1e8))
  .map((ar) => [...ar.tracks].sort((a, b) => (a.views ?? 0) - (b.views ?? 0))[0])
  .slice(0, 24);
const FRESH = seeded(CATALOG, 99).slice(0, 24);

export const Discover = memo(function Discover({ recents }: { recents: string[] }) {
  const a = useActions();
  const last = tracksOf(recents)[0] as Track | undefined;
  const [shelves, setShelves] = useState<Shelf[]>([]);
  useEffect(() => {
    let here = true;
    loadShelves(last, (s) => here && setShelves(s));
    return () => {
      here = false;
    };
  }, [last]);
  const surprise = () => a.radio(CATALOG[Math.floor(Math.random() * CATALOG.length)]);
  return (
    <div className="screen">
      <h1>Discover</h1>
      <div className="tiles">
        <Tile icon={<RadioIcon size={24} />} label="Surprise me" onClick={surprise} />
        {last && <Tile icon={<Art track={last} />} label={`Radio: ${last.title}`} onClick={() => a.radio(last)} />}
        {ARTISTS.slice(0, 6).map((ar) => (
          <Tile key={ar.name} icon={<Art track={ar.tracks[0]} />} label={`${ar.name} radio`} onClick={() => a.radio(ar.tracks[0])} />
        ))}
      </div>
      <Carousel title="Fresh finds" tracks={FRESH} />
      <Carousel title="Nepali discoveries" tracks={NEPAL_HITS} />
      <Carousel title="Hindi hits" tracks={HINDI} />
      <Carousel title="Global hits" tracks={GLOBAL} />
      <Carousel title="Hidden gems" tracks={GEMS} />
      <Carousel title="DJ remixes" tracks={REMIXES} />
      {shelves.map((s) => (
        <Carousel key={s.title} title={s.title} tracks={s.tracks} />
      ))}
      <ArtistStrip artists={ARTISTS.slice(0, 40)} />
    </div>
  );
});

// ---------- Library ----------

export const LibraryScreen = memo(function LibraryScreen({ user }: { user: UserData }) {
  const [naming, setNaming] = useState(false);
  const [sort, setSort] = useState<"new" | "name">("new");
  const lists = allLists(user.playlists);
  if (sort === "name") lists.sort((x, y) => x.name.localeCompare(y.name));
  const artists = useMemo(() => {
    const songs = new Set([...user.likes, ...user.recents]);
    return ARTISTS.filter((ar) => ar.tracks.some((t) => songs.has(t.id))).slice(0, 24);
  }, [user.likes, user.recents]);
  return (
    <div className="screen library">
      <h1>Your library</h1>
      <div className="tiles">
        <Tile icon={<HeartIcon filled />} label={`Liked songs · ${user.likes.length}`} onClick={() => go("/liked")} />
        <Tile icon={<ClockIcon />} label="Listening history" onClick={() => go("/history")} />
        <Tile icon={<PlayIcon />} label="Queue" onClick={() => go("/queue")} />
        <Tile icon={<ImportIcon />} label="Import playlist" onClick={() => go("/import/spotify")} />
        <Tile icon={<PlusIcon />} label="Your music files" onClick={() => go("/files")} />
      </div>
      <section className="section">
        <SectionHead title="Playlists">
          <button type="button" className="chip" onClick={() => setSort(sort === "new" ? "name" : "new")}>
            {sort === "new" ? "Newest first" : "A to Z"}
          </button>
        </SectionHead>
        <div className="grid">
          <button type="button" className="card" onClick={() => setNaming(true)}>
            <span className="card-art new-list">
              <PlusIcon size={36} />
            </span>
            <span className="card-title">New playlist</span>
          </button>
          {lists.map((p) => (
            <ListCard key={p.id} list={p} />
          ))}
        </div>
      </section>
      {artists.length > 0 && <ArtistStrip artists={artists} title="Artists you play" />}
      {naming && (
        <Dialog title="New playlist" onClose={() => setNaming(false)}>
          <NameForm
            action="Create"
            onDone={(name) => {
              setNaming(false);
              go(`/playlist?id=${createPlaylist(name).id}`);
            }}
          />
        </Dialog>
      )}
    </div>
  );
});

export function LikedScreen({ likes }: { likes: string[] }) {
  const tracks = tracksOf(likes);
  return (
    <div className="screen">
      <Back />
      <h1>Liked songs</h1>
      <PlayRow tracks={tracks} from="Liked songs" />
      {!tracks.length && <p className="empty">Songs you like are kept here. Use the heart on any song.</p>}
      <div className="list">
        {tracks.map((t) => (
          <TrackRow key={t.id} track={t} list={tracks} from="Liked songs" />
        ))}
      </div>
    </div>
  );
}

export function HistoryScreen({ user }: { user: UserData }) {
  const days: { day: string; tracks: Track[] }[] = [];
  for (const p of user.history.slice(0, 300)) {
    const t = TRACK_BY_ID.get(p.id);
    if (!t) continue;
    const day = new Date(p.at).toLocaleDateString(undefined, { weekday: "long", month: "long", day: "numeric" });
    if (days.at(-1)?.day !== day) days.push({ day, tracks: [] });
    const d = days.at(-1)!;
    if (!d.tracks.includes(t)) d.tracks.push(t);
  }
  return (
    <div className="screen">
      <Back />
      <h1>Listening history</h1>
      {!days.length && <p className="empty">{user.settings.history ? "Songs you play are listed here." : "History is off. You can turn it on in Settings."}</p>}
      {days.map((d) => (
        <section key={d.day} className="section">
          <SectionHead title={d.day} />
          <div className="list">
            {d.tracks.map((t) => (
              <TrackRow key={t.id} track={t} list={d.tracks} from="History" />
            ))}
          </div>
        </section>
      ))}
    </div>
  );
}

// ---------- one playlist ----------

/** A link that carries the whole playlist, so it opens on any device. */
const shareLink = (name: string, ids: string[]) => `${location.origin}/playlist?${new URLSearchParams({ name, songs: ids.join("~") })}`;

export function PlaylistScreen({ query, playlists }: { query: URLSearchParams; playlists: Playlist[] }) {
  const id = query.get("id");
  const shared = query.get("songs");
  const list: AnyList | undefined = shared
    ? { id: "", name: (query.get("name") ?? "Shared playlist").slice(0, 80), note: "Shared with you", tracks: tracksOf(shared.split("~").slice(0, 500)) }
    : allLists(playlists).find((p) => p.id === id);
  if (!list)
    return (
      <div className="screen">
        <Back />
        <p className="empty">This playlist isn’t on this device.</p>
      </div>
    );
  return <PlaylistPage key={list.id} list={list} />;
}

type Order = "own" | "title" | "artist" | "plays";

function PlaylistPage({ list }: { list: AnyList }) {
  const [asking, setAsking] = useState<"rename" | "delete" | null>(null);
  const [updating, setUpdating] = useState(false);
  const [editing, setEditing] = useState(false);
  const [q, setQ] = useState("");
  const [order, setOrder] = useState<Order>("own");
  const { mine, tracks } = list;
  const ids = tracks.map((t) => t.id);
  const word = q.trim().toLowerCase();
  const shown = tracks.filter((t) => `${t.title} ${t.artist}`.toLowerCase().includes(word));
  if (order === "title" || order === "artist") shown.sort((a, b) => a[order].localeCompare(b[order]));
  if (order === "plays") shown.sort((a, b) => (b.views ?? 0) - (a.views ?? 0));
  const waiting = (mine?.wanted ?? []).filter((w) => !w.id && !w.missing).length;
  const minutes = Math.round(tracks.reduce((n, t) => n + (t.duration ?? 0), 0) / 60);
  const rows = mine ? rowsOf(mine, shown) : shown;
  // The order can be changed while it is the playlist's own, and complete.
  const free = mine && order === "own" && !word && rows.every((r) => !("want" in r));
  const change = (how: (list: Track[]) => Track[]) => {
    const now = userStore.get().playlists.find((p) => p.id === list.id);
    if (!now) return;
    const before = tracksOf(now.trackIds);
    const after = how(before);
    editPlaylist(now.id, { trackIds: after.map((t) => t.id) });
    getEngine().follow(before, after);
  };
  const update = async () => {
    setUpdating(true);
    try {
      const n = await updateFromSpotify(mine!);
      toast(n ? `${n} new ${n === 1 ? "song" : "songs"} from Spotify` : "Already up to date");
    } catch (e) {
      toast((e as Error).message);
    }
    setUpdating(false);
  };
  const copy = (name: string) => {
    const p = createPlaylist(name, ids);
    toast(`Saved as ${p.name}`);
    go(`/playlist?id=${p.id}`);
  };
  return (
    <div className="screen artist-page">
      <div className="playlist-hero">
        <Back />
        <span className="playlist-cover">
          <Mosaic tracks={tracks} />
        </span>
        <div>
          <h1>{list.name}</h1>
          <span className="playlist-meta">
            {list.note} · {tracks.length + waiting} songs{!waiting && minutes > 0 && ` · ${minutes} min`}
          </span>
          {mine?.about && <p>{mine.about}</p>}
        </div>
      </div>
      <PlayRow tracks={shown} from={list.name}>
        {!mine && (
          <button type="button" className="pill" onClick={() => copy(list.name)}>
            <PlusIcon size={20} /> Save a copy
          </button>
        )}
        <button type="button" className="icon-btn" aria-label="Share playlist" disabled={!ids.length} onClick={() => void share(list.name, shareLink(list.name, ids))}>
          <ShareIcon />
        </button>
        {mine && (
          <button type="button" className="icon-btn" aria-label="Delete playlist" onClick={() => setAsking("delete")}>
            <TrashIcon />
          </button>
        )}
      </PlayRow>
      <div className="chips">
        {mine && (
          <>
            {mine.from === "spotify" && mine.link && (
              <button type="button" className="chip" disabled={updating} onClick={() => void update()}>
                {updating ? "Updating…" : "Update from Spotify"}
              </button>
            )}
            <button type="button" className={`chip ${editing ? "on" : ""}`} aria-pressed={editing} onClick={() => setEditing(!editing)}>
              {editing ? "Done" : "Edit songs"}
            </button>
            <button type="button" className="chip" onClick={() => setAsking("rename")}>
              Name and description
            </button>
            <button type="button" className="chip" onClick={() => copy(`${list.name} copy`)}>
              Duplicate
            </button>
          </>
        )}
        {!editing && tracks.length > 5 && (
          <>
            <select className="chip" aria-label="Sort songs" value={order} onChange={(e) => setOrder(e.target.value as Order)}>
              <option value="own">Playlist order</option>
              <option value="title">Title</option>
              <option value="artist">Artist</option>
              <option value="plays">Most played</option>
            </select>
            <input className="chip find" type="search" placeholder="Find in playlist" aria-label="Find in playlist" value={q} onChange={(e) => setQ(e.target.value)} />
          </>
        )}
      </div>
      {mine && <ImportProgress list={mine} />}
      {!tracks.length && !mine?.wanted && <p className="empty">Nothing here yet. Open the menu on any song and choose “Add to playlist”.</p>}
      {mine && (editing || free) ? (
        <SortableRows tracks={tracks} from={list.name} onEdit={change} handles={editing} numbered={!editing} />
      ) : (
        <div className="list">
          {(order === "own" && !word ? rows : shown).map((t, i) =>
            "want" in t ? (
              <PendingRow key={`w${t.at}`} list={mine!} want={t.want} at={t.at} index={i + 1} />
            ) : (
              <TrackRow key={t.id} track={t} list={shown} from={list.name} index={i + 1} />
            ),
          )}
        </div>
      )}
      {mine && <ImportMissing list={mine} />}
      {asking === "rename" && mine && (
        <Dialog title="Name and description" onClose={() => setAsking(null)}>
          <textarea
            className="field"
            rows={2}
            maxLength={300}
            placeholder="Description"
            aria-label="Description"
            defaultValue={mine.about}
            onChange={(e) => editPlaylist(mine.id, { about: e.target.value })}
          />
          <NameForm
            value={mine.name}
            action="Save"
            onDone={(name) => {
              editPlaylist(mine.id, { name: name.trim() });
              setAsking(null);
            }}
          />
        </Dialog>
      )}
      {asking === "delete" && mine && (
        <Dialog title={`Delete ${mine.name}?`} onClose={() => setAsking(null)}>
          <p>The songs stay in WUBZ. Only the playlist goes.</p>
          <div className="play-row">
            <button
              type="button"
              className="pill primary"
              onClick={() => {
                deletePlaylist(mine.id);
                go("/library");
              }}
            >
              Delete playlist
            </button>
            <button type="button" className="pill" onClick={() => setAsking(null)}>
              Keep it
            </button>
          </div>
        </Dialog>
      )}
    </div>
  );
}

// ---------- one artist ----------

export const ArtistScreen = memo(function ArtistScreen({ artist, likes }: { artist: ArtistInfo; likes: string[] }) {
  const a = useActions();
  const tracks = useMemo(() => [...artist.tracks].sort((x, y) => (y.views ?? 0) - (x.views ?? 0)), [artist]);
  const similar = useMemo(() => {
    // Artists whose songs a radio from this artist would play.
    const found = new Set(radio(tracks[0], 60).map((t) => t.artist));
    return ARTISTS.filter((ar) => ar !== artist && found.has(ar.name)).slice(0, 14);
  }, [artist, tracks]);
  const unliked = tracks.filter((t) => !likes.includes(t.id));
  return (
    <div className="screen artist-page">
      <div className="artist-hero">
        <Back to="/" />
        {/* eslint-disable-next-line @next/next/no-img-element */}
        <img src={thumb(tracks[0])} alt="" />
        <div className="artist-hero-text">
          <h1>{artist.name}</h1>
          <span>{tracks.length} songs</span>
        </div>
      </div>
      <PlayRow tracks={tracks} from={artist.name}>
        <button type="button" className="pill" onClick={() => a.radio(tracks[0])}>
          <RadioIcon /> Radio
        </button>
        <button
          type="button"
          className="icon-btn"
          aria-label="Like all songs"
          disabled={!unliked.length}
          onClick={() => {
            unliked.forEach((t) => toggleLike(t.id));
            toast(`Liked ${unliked.length} songs`);
          }}
        >
          <HeartIcon filled={!unliked.length} />
        </button>
      </PlayRow>
      <div className="list">
        {tracks.map((t, i) => (
          <TrackRow key={t.id} track={t} list={tracks} from={artist.name} index={i + 1} />
        ))}
      </div>
      {similar.length > 0 && <ArtistStrip artists={similar} title="Similar artists" />}
    </div>
  );
});

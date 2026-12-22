"use client";

import { memo, useDeferredValue, useEffect, useState } from "react";
import { ARTISTS, CATALOG, HITS, thumb, type Track } from "../lib/catalog";
import { spotifyPlaylistId, youtubeId } from "../lib/match";
import { lookUpVideo, searchYouTube, youTubeReady, type Found } from "../lib/outside";
import { go } from "../lib/nav";
import { addSearch, clearSearches, type Playlist } from "../lib/userdata";
import { CloseIcon, ClockIcon, SearchNavIcon } from "./icons";
import { ListCard, allLists } from "./screens";
import { SectionHead, TrackRow, useActions } from "./ui";

const plain = (s: string) =>
  s
    .toLowerCase()
    .normalize("NFD")
    .replace(/[\u0300-\u036f]/g, "");
const TEXT = CATALOG.map((t) => [plain(`${t.title} ${t.artist}`), plain(t.title), t] as const);

function findSongs(q: string): Track[] {
  const words = plain(q).split(/\s+/).filter(Boolean);
  const start = words.join(" ");
  return TEXT.filter(([all]) => words.every((w) => all.includes(w)))
    .sort(([, a, x], [, b, y]) => +b.startsWith(start) - +a.startsWith(start) || (y.views ?? 0) - (x.views ?? 0))
    .map(([, , t]) => t);
}

const PROBLEM: Record<NonNullable<Found["error"]>, string> = {
  "not-configured": "YouTube search isn’t set up on this copy of WUBZ yet. You can still paste a YouTube link above.",
  quota: "YouTube search has used up today’s limit. Paste a YouTube link instead, or try again tomorrow.",
  "slow-down": "That was a lot of searches. Try again in a minute.",
  unreachable: "Can’t reach YouTube right now. Check your connection.",
};

/** YouTube's answer for these words or this link, asked for once typing stops. */
function useYouTube(q: string, link: string | null) {
  const [got, setGot] = useState<{ q: string } & Found>({ q: "", tracks: [] });
  useEffect(() => {
    if (!link && q.length < 3) return;
    const stop = new AbortController();
    const timer = window.setTimeout(
      async () => {
        try {
          const found: Found = link
            ? await lookUpVideo(link, stop.signal)
            : (await youTubeReady())
              ? await searchYouTube(q, stop.signal)
              : { tracks: [], error: "not-configured" };
          if (!stop.signal.aborted) setGot({ q, ...found });
        } catch {}
      },
      link ? 0 : 600,
    );
    return () => {
      stop.abort();
      window.clearTimeout(timer);
    };
  }, [q, link]);
  return got.q === q ? got : null;
}

type Show = "all" | "songs" | "artists" | "playlists" | "youtube";
const SHOW: [Show, string][] = [
  ["all", "All"],
  ["songs", "Songs"],
  ["artists", "Artists"],
  ["playlists", "Playlists"],
  ["youtube", "YouTube"],
];

function Results({ q, show, playlists }: { q: string; show: Show; playlists: Playlist[] }) {
  const a = useActions();
  const link = youtubeId(q);
  const spotify = spotifyPlaylistId(q);
  const yt = useYouTube(q, link);
  if (spotify)
    return (
      <div className="empty">
        <p>That’s a Spotify playlist.</p>
        <button type="button" className="pill primary" onClick={() => go(`/import/spotify?url=${encodeURIComponent(q)}`)}>
          Import it
        </button>
      </div>
    );
  const want = (s: Show) => show === "all" || show === s;
  const words = plain(q).split(/\s+/).filter(Boolean);
  const all = (text: string) => words.every((w) => plain(text).includes(w));
  const songs = link || !want("songs") ? [] : findSongs(q);
  const artists = link || !want("artists") ? [] : ARTISTS.filter((ar) => all(ar.name)).slice(0, 12);
  const lists = link || !want("playlists") ? [] : allLists(playlists).filter((p) => all(p.name));
  const from = `Search: ${q}`;
  const empty = !songs.length && !artists.length && !lists.length;
  const web = want("youtube") || !!link;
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
      {lists.length > 0 && (
        <section className="section">
          <SectionHead title="Playlists" />
          <div className="carousel">
            {lists.map((p) => (
              <ListCard key={p.id} list={p} />
            ))}
          </div>
        </section>
      )}
      {songs.length > 0 && (
        <section className="section">
          <SectionHead title="On WUBZ" />
          <div className="list">
            {songs.slice(0, show === "all" ? 20 : 100).map((t) => (
              <TrackRow key={t.id} track={t} list={songs} from={from} />
            ))}
          </div>
        </section>
      )}
      {empty && !web && <p className="empty">Nothing on WUBZ matches “{q}”.</p>}
      {web && (link || q.length > 2) && (
        <section className="section">
          <SectionHead title="From YouTube" />
          {empty && !link && show === "all" && <p className="dim">Not in the WUBZ catalog, so here is what YouTube has.</p>}
          {!yt && (
            <div className="list" aria-label="Loading">
              {[0, 1, 2].map((i) => (
                <div key={i} className="skeleton" />
              ))}
            </div>
          )}
          {yt?.error && <p className="dim">{PROBLEM[yt.error]}</p>}
          {yt && !yt.error && !yt.tracks.length && (
            <p className="dim">{link ? "This video is private, removed, or can’t be played outside YouTube." : "YouTube has no match either."}</p>
          )}
          <div className="list">
            {yt?.tracks.map((t) => (
              <TrackRow key={t.id} track={t} list={yt.tracks} from="YouTube" />
            ))}
          </div>
          {yt?.error && !link && (
            <a className="pill" target="_blank" rel="noreferrer" href={`https://www.youtube.com/results?search_query=${encodeURIComponent(q)}`}>
              Search on YouTube
            </a>
          )}
        </section>
      )}
    </>
  );
}

function SearchScreen({ searches, playlists, youtube }: { searches: string[]; playlists: Playlist[]; youtube: boolean }) {
  const [q, setQ] = useState("");
  const dq = useDeferredValue(q.trim());
  const [show, setShow] = useState<Show>(youtube ? "youtube" : "all");
  return (
    <div
      className="screen"
      // A search is worth remembering once something in it was used.
      onClickCapture={(e) => dq && !youtubeId(dq) && (e.target as Element).closest(".row-main, .artist-chip, .card") && addSearch(dq)}
    >
      <label className="searchbar">
        <SearchNavIcon />
        <input
          id="app-search"
          type="search"
          placeholder="Songs, artists, playlists or a link"
          value={q}
          onChange={(e) => setQ(e.target.value)}
          onKeyDown={(e) => e.key === "Enter" && dq && addSearch(dq)}
          autoComplete="off"
          enterKeyHint="search"
        />
        {q && (
          <button type="button" className="icon-btn" aria-label="Clear" onClick={() => setQ("")}>
            <CloseIcon size={20} />
          </button>
        )}
      </label>
      <div className="chips search-kinds">
        {SHOW.map(([id, label]) => (
          <button key={id} type="button" className={`chip ${show === id ? "on" : ""}`} aria-pressed={show === id} onClick={() => setShow(id)}>
            {label}
          </button>
        ))}
      </div>
      {dq ? (
        <Results q={dq} show={show} playlists={playlists} />
      ) : (
        <>
          {searches.length > 0 && (
            <section className="section">
              <SectionHead title="Recent searches">
                <button type="button" className="text-btn" onClick={clearSearches}>
                  Clear
                </button>
              </SectionHead>
              <div className="chips wrap">
                {searches.map((s) => (
                  <button key={s} type="button" className="chip" onClick={() => setQ(s)}>
                    <ClockIcon size={16} /> {s}
                  </button>
                ))}
              </div>
            </section>
          )}
          <section className="section">
            <SectionHead title="Popular artists" />
            <div className="chips wrap">
              {ARTISTS.slice(0, 16).map((ar) => (
                <button key={ar.name} type="button" className="chip" onClick={() => setQ(ar.name)}>
                  {ar.name}
                </button>
              ))}
            </div>
          </section>
          <section className="section">
            <SectionHead title="Most played" />
            <div className="list">
              {HITS.slice(0, 8).map((t) => (
                <TrackRow key={t.id} track={t} list={HITS} from="All-time hits" />
              ))}
            </div>
          </section>
        </>
      )}
    </div>
  );
}

export default memo(SearchScreen);

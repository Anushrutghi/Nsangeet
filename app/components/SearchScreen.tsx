"use client";

import { memo, useDeferredValue, useEffect, useState } from "react";
import { ARTISTS, CATALOG, HITS, thumb, type Track } from "../lib/catalog";
import { spotifyLink, youtubeId } from "../lib/match";
import { lookUpVideo, searchYouTube, type Found, type Problem } from "../lib/outside";
import { addSearch, clearSearches, type Playlist } from "../lib/userdata";
import { CloseIcon, ClockIcon, SearchNavIcon } from "./icons";
import { SpotifyPaste } from "./ImportScreen";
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

const PROBLEM: Record<Problem, string> = {
  "slow-down": "That was a lot of searches. Try again in a minute.",
  busy: "YouTube is limiting searches from here for now. Try again in a few minutes. Links and WUBZ songs still work.",
  unreachable: "Can’t reach YouTube right now.",
};

/** YouTube's answer for these words or this link, asked for once typing stops, or at once when `sure`. */
function useYouTube(q: string, link: string | null, off: boolean, attempt: number, sure: boolean) {
  const [got, setGot] = useState<{ q: string; attempt: number } & Found>({ q: "", attempt: 0, tracks: [] });
  useEffect(() => {
    if (off || (!link && q.length < 3)) return;
    const stop = new AbortController();
    const timer = window.setTimeout(
      async () => {
        try {
          const found = await (link ? lookUpVideo(link, stop.signal) : searchYouTube(q, stop.signal));
          if (!stop.signal.aborted) setGot({ q, attempt, ...found });
        } catch {}
      },
      link || sure ? 0 : 350,
    );
    return () => {
      stop.abort();
      window.clearTimeout(timer);
    };
  }, [q, link, off, attempt, sure]);
  return got.q === q && got.attempt === attempt ? got : null;
}

type Show = "all" | "songs" | "artists" | "playlists" | "youtube";
const SHOW: [Show, string][] = [
  ["all", "All"],
  ["songs", "Songs"],
  ["artists", "Artists"],
  ["playlists", "Playlists"],
  ["youtube", "YouTube"],
];

function Results({ q, sure, show, playlists }: { q: string; sure: boolean; show: Show; playlists: Playlist[] }) {
  const a = useActions();
  const link = youtubeId(q);
  const spotify = spotifyLink(q);
  const [attempt, setAttempt] = useState(0);
  const yt = useYouTube(q, link, !!spotify, attempt, sure);
  if (spotify) return <SpotifyPaste url={spotify.url} />;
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
          {yt?.error && (
            <button type="button" className="pill" onClick={() => setAttempt(attempt + 1)}>
              Try again
            </button>
          )}
        </section>
      )}
    </>
  );
}

function SearchScreen({ searches, playlists, youtube }: { searches: string[]; playlists: Playlist[]; youtube: boolean }) {
  const [q, setQ] = useState("");
  const dq = useDeferredValue(q.trim());
  /** The words that Search was pressed for. */
  const [sent, setSent] = useState("");
  const [show, setShow] = useState<Show>(youtube ? "youtube" : "all");
  return (
    <div
      className="screen"
      // A search is worth remembering once something in it was used.
      onClickCapture={(e) => dq && !youtubeId(dq) && !spotifyLink(dq) && (e.target as Element).closest(".row-main, .artist-chip, .card") && addSearch(dq)}
    >
      <label className="searchbar">
        <SearchNavIcon />
        <input
          id="app-search"
          type="search"
          placeholder="Songs, artists, playlists or a link"
          value={q}
          onChange={(e) => setQ(e.target.value)}
          onKeyDown={(e) => {
            if (e.key !== "Enter" || e.nativeEvent.isComposing) return;
            setSent(q.trim());
            if (dq && !spotifyLink(dq)) addSearch(dq);
          }}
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
        <Results q={dq} sure={sent === dq} show={show} playlists={playlists} />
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

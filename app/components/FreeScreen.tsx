"use client";

import { memo, useEffect, useMemo, useState, useSyncExternalStore } from "react";
import approved from "../data/approved.json";
import { CATALOG, TRACK_BY_ID, formatTime, type Track } from "../lib/catalog";
import { freePlayer, type FreeTrack } from "../lib/freeplayer";
import { CloseIcon, NextIcon, PauseIcon, PlayIcon, SearchNavIcon } from "./icons";
import { SeekBar } from "./PlayerSheet";
import { SectionHead, TrackCard, TrackRow } from "./ui";

const APPROVED = approved as FreeTrack[];

/** Hand-picked hits, biggest first. They play on the decks like the rest of the catalog. */
const TOP = [
  {
    title: "Top Hindi",
    ids: [
      "hi-arijit-singh-kesariya",
      "hi-arijit-singh-tum-hi-ho",
      "hi-arijit-singh-sajni",
      "hi-arijit-singh-apna-bana-le",
      "hi-arijit-singh-chaleya",
      "hi-jasleen-royal-heeriye",
      "hi-king-maan-meri-jaan",
      "hi-jubin-nautiyal-raataan-lambiyan",
      "hi-anuv-jain-husn",
      "hi-anuv-jain-jo-tum-mere-ho",
      "hi-arijit-singh-satranga",
      "hi-vishal-mishra-pehle-bhi-main",
      "hi-arijit-singh-channa-mereya",
      "hi-alka-yagnik-agar-tum-saath-ho",
      "hi-atif-aslam-tera-hone-laga-hoon",
    ],
  },
  {
    title: "Top English",
    ids: [
      "en-lady-gaga-die-with-a-smile",
      "en-rose-apt",
      "en-billie-eilish-birds-of-a-feather",
      "en-the-weeknd-blinding-lights",
      "en-ed-sheeran-shape-of-you",
      "en-kendrick-lamar-not-like-us",
      "en-sabrina-carpenter-espresso",
      "en-the-weeknd-starboy",
      "en-post-malone-sunflower",
      "en-harry-styles-as-it-was",
      "en-taylor-swi-cruel-summer",
      "en-ed-sheeran-perfect",
      "en-lewis-capaldi-someone-you-loved",
      "en-the-kid-laroi-stay",
      "en-imagine-dragons-believer",
    ],
  },
  {
    title: "Top Nepali",
    ids: [
      "ne-sushant-kc-bardali",
      "ne-sushant-kc-sarangi",
      "ne-sushant-kc-parkha-na",
      "ne-sushant-kc-gayo-ta-gayo",
      "ne-sushant-kc-kya-kardi",
      "ne-sushant-kc-risaune-bhaye",
      "ne-sajjan-raj-vaidya-hataarindai-bataasindai",
      "ne-sajjan-raj-vaidya-sasto-mutu",
      "ne-sajjan-raj-vaidya-chitthi-bhitra",
      "ne-bartika-eam-rai-najeek",
      "ne-bartika-eam-rai-khai",
      "ne-samir-shrestha-timi-bhayea-kafi",
      "ne-bipul-chettri-syndicate",
      "ne-john-rai-sadhana",
      "ne-sabin-rai-komal-tyo-timro",
    ],
  },
].map(({ title, ids }) => ({
  title,
  tracks: ids.map((id) => TRACK_BY_ID.get(id)).filter((t): t is Track => !!t),
}));

const CHIPS: { label: string; query: string }[] = [
  { label: "Popular", query: "" },
  { label: "Nepal", query: "q=nepal" },
  { label: "Hindi", query: "q=hindi" },
  { label: "Bollywood", query: "q=bollywood" },
  { label: "Lo-fi", query: "tag=lofi" },
  { label: "Hip-hop", query: "tag=hiphop" },
  { label: "Pop", query: "tag=pop" },
  { label: "Electronic", query: "tag=electronic" },
  { label: "Rock", query: "tag=rock" },
  { label: "Jazz", query: "tag=jazz" },
  { label: "Ambient", query: "tag=ambient" },
  { label: "Acoustic", query: "tag=acoustic" },
];

const getId = () => freePlayer.get().track?.id ?? null;
const getPlaying = () => freePlayer.get().playing;
/** Id of the loaded song, or null while this player is closed. */
export const useFreeId = () => useSyncExternalStore(freePlayer.subscribe, getId, () => null);
export const useFreePlaying = () => useSyncExternalStore(freePlayer.subscribe, getPlaying, () => false);

function Cover({ track }: { track: FreeTrack }) {
  return (
    <span className="art">
      {/* eslint-disable-next-line @next/next/no-img-element */}
      {track.image && <img src={track.image} alt="" loading="lazy" draggable={false} />}
    </span>
  );
}

const FreeRow = memo(function FreeRow({ track, list, now }: { track: FreeTrack; list: FreeTrack[]; now: boolean }) {
  return (
    <div className={`row ${now ? "now" : ""}`}>
      <button type="button" className="row-main" onClick={() => freePlayer.play(list, track)}>
        <span className="row-art">
          <Cover track={track} />
        </span>
        <span className="row-text">
          <span className="row-title">{track.title}</span>
          <span className="row-sub">
            {track.artist} · {formatTime(track.duration)}
          </span>
        </span>
      </button>
    </div>
  );
});

type Result = { key: string; tracks: FreeTrack[]; more: boolean; error: string | null };

export const FreeScreen = memo(function FreeScreen() {
  const nowId = useFreeId();
  const [text, setText] = useState("");
  const [typed, setTyped] = useState("");
  const [chip, setChip] = useState("");
  const [offset, setOffset] = useState(0);
  const [attempt, setAttempt] = useState(0);
  const [res, setRes] = useState<Result>({ key: "", tracks: [], more: false, error: null });

  useEffect(() => {
    const id = window.setTimeout(() => {
      setTyped(text.trim());
      setOffset(0);
    }, 400);
    return () => window.clearTimeout(id);
  }, [text]);

  const query = typed ? `q=${encodeURIComponent(typed)}` : chip;
  const key = `${query}&offset=${offset}&try=${attempt}`;
  useEffect(() => {
    const ctl = new AbortController();
    (async () => {
      let next: { tracks?: FreeTrack[]; more?: boolean; error?: string };
      try {
        const r = await fetch(`/api/songs?${query}&offset=${offset}`, { signal: ctl.signal });
        next = await r.json();
      } catch {
        next = { error: "Can’t load songs. Check your connection." };
      }
      if (ctl.signal.aborted) return;
      setRes((old) => {
        const before = offset ? old.tracks : [];
        const seen = new Set(before.map((t) => t.id));
        return {
          key,
          tracks: [...before, ...(next.tracks ?? []).filter((t) => !seen.has(t.id))],
          more: !!next.more,
          error: next.error ?? null,
        };
      });
    })();
    return () => ctl.abort();
  }, [key, query, offset]);

  const hits = useMemo(() => {
    const words = typed.toLowerCase().split(/\s+/).filter(Boolean);
    if (!words.length) return [];
    return CATALOG.filter((t) => {
      const name = `${t.title} ${t.artist}`.toLowerCase();
      return words.every((w) => name.includes(w));
    }).slice(0, 20);
  }, [typed]);

  const loading = res.key !== key;
  const tracks = loading && !offset ? [] : res.tracks;

  return (
    <div className="screen free">
      <SectionHead title="BG Play" />
      <label className="searchbar">
        <SearchNavIcon />
        <input
          type="search"
          placeholder="Search songs…"
          value={text}
          onChange={(e) => setText(e.target.value)}
          autoComplete="off"
        />
        {text && (
          <button type="button" className="icon-btn" aria-label="Clear" onClick={() => setText("")}>
            <CloseIcon size={20} />
          </button>
        )}
      </label>
      {typed
        ? hits.length > 0 && (
            <section className="section">
              <SectionHead title="Songs" />
              <div className="list">
                {hits.map((t) => (
                  <TrackRow key={t.id} track={t} list={hits} from="BG Play search" />
                ))}
              </div>
            </section>
          )
        : TOP.map(({ title, tracks: top }) => (
            <section className="section" key={title}>
              <SectionHead title={title} />
              <div className="carousel">
                {top.map((t) => (
                  <TrackCard key={t.id} track={t} list={top} from={title} />
                ))}
              </div>
            </section>
          ))}

      {APPROVED.length > 0 && !typed && (
        <section className="section">
          <SectionHead title="From our artists" sub="Shared with permission" />
          {APPROVED.map((t) => (
            <FreeRow key={t.id} track={t} list={APPROVED} now={nowId === t.id} />
          ))}
        </section>
      )}

      <div className="section">
        <SectionHead title="Plays with screen locked" sub="Independent artists" />
      </div>
      <div className="chips">
        {CHIPS.map((c) => (
          <button
            key={c.label}
            type="button"
            className={`chip ${!typed && chip === c.query ? "on" : ""}`}
            onClick={() => {
              setText("");
              setTyped("");
              setChip(c.query);
              setOffset(0);
            }}
          >
            {c.label}
          </button>
        ))}
      </div>
      <div className="list">
        {tracks.map((t) => (
          <FreeRow key={t.id} track={t} list={tracks} now={nowId === t.id} />
        ))}
      </div>
      <div className="free-foot" aria-live="polite">
        {loading ? (
          "Loading…"
        ) : res.error ? (
          <>
            <span>{res.error}</span>
            <button type="button" className="chip" onClick={() => setAttempt((n) => n + 1)}>
              Try again
            </button>
          </>
        ) : !tracks.length ? (
          "No songs found."
        ) : (
          res.more && (
            <button type="button" className="chip" onClick={() => setOffset((n) => n + 50)}>
              Show more
            </button>
          )
        )}
      </div>
    </div>
  );
});

/** Mini-player shown in place of the decks' one while a free song is loaded. */
export function FreeMini() {
  const s = useSyncExternalStore(freePlayer.subscribe, freePlayer.get, freePlayer.server);
  const t = s.track;
  if (!t) return null;
  return (
    <div className={`mini tint free-mini ${s.playing ? "playing" : ""}`}>
      <SeekBar time={s.time} duration={s.duration} onSeek={freePlayer.seek} compact />
      <div className="mini-row">
        <Cover track={t} />
        <div className="mini-text">
          <b>{t.title}</b>
          <small>
            {s.error ?? t.artist}
          </small>
        </div>
        <button
          type="button"
          className="icon-btn"
          aria-label={s.playing ? "Pause" : "Play"}
          onClick={freePlayer.toggle}
        >
          {s.playing ? <PauseIcon size={30} /> : <PlayIcon size={32} />}
        </button>
        <button type="button" className="icon-btn" aria-label="Next" onClick={() => freePlayer.step(1)}>
          <NextIcon size={28} />
        </button>
        <button type="button" className="icon-btn" aria-label="Close player" onClick={freePlayer.close}>
          <CloseIcon size={20} />
        </button>
      </div>
    </div>
  );
}

"use client";

import { memo, useMemo } from "react";
import { CATALOG, HITS, NEPAL_HITS, PLAYLISTS, REMIXES, TRACK_BY_ID, type Track } from "../lib/catalog";
import { getEngine, useEngine, type Side } from "../lib/engine";
import { NextIcon, PlayIcon } from "./icons";
import Lyrics from "./Lyrics";
import { Art, SectionHead, TrackCard } from "./ui";

type Source = { label: string; tracks: Track[] };

const LENGTHS = [30, 45, 60, 90];

/** Counts down to the next song's drop. Follows the video's own clock. */
function Drop({ side }: { side: Side }) {
  const s = useEngine(true);
  const deck = s.decks[side];
  const end = s.remix.ends[side];
  const left = end == null ? null : Math.max(0, (end - deck.time) / (deck.rate || 1));
  return (
    <div className={`drop ${left != null && left < 10 ? "hot" : ""}`}>
      <b>{left == null ? "–" : Math.ceil(left)}</b>
      <small>to the drop</small>
    </div>
  );
}

function DropLine({ side }: { side: Side }) {
  const s = useEngine(true);
  const end = s.remix.ends[side];
  const left = end == null ? s.remix.segLen : end - s.decks[side].time;
  const done = Math.min(1, Math.max(0, 1 - left / s.remix.segLen));
  return (
    <div className="drop-line" aria-hidden="true">
      <i style={{ transform: `scaleX(${done})` }} />
    </div>
  );
}

function Words({ side }: { side: Side }) {
  const deck = useEngine(true).decks[side];
  return <Lyrics track={deck.track} time={deck.time} videoDuration={deck.duration} playing={deck.playing} rate={deck.rate} />;
}

function OnAir({ track, side }: { track: Track; side: Side }) {
  const engine = getEngine();
  const { source } = useEngine().remix;
  return (
    <div className="screen remix on-air">
      <div className="on-air-top">
        <div>
          <small>Remix · {source}</small>
          <h1>{track.title}</h1>
          <p>{track.artist}</p>
        </div>
        <Drop side={side} />
      </div>
      <Words side={side} />
      <DropLine side={side} />
      <div className="chips">
        <button type="button" className="pill primary" onClick={() => engine.next()}>
          <NextIcon /> Drop next
        </button>
        <button type="button" className="pill" onClick={() => engine.stopRemix()}>
          End remix
        </button>
      </div>
    </div>
  );
}

function RemixScreen({ likes }: { likes: string[] }) {
  const engine = getEngine();
  const s = useEngine();
  const sources = useMemo<Source[]>(() => {
    const liked = likes.map((id) => TRACK_BY_ID.get(id)).filter((t): t is Track => !!t);
    return [
      { label: "All-time hits", tracks: HITS },
      { label: "Biggest in Nepal", tracks: NEPAL_HITS },
      { label: "Everything", tracks: CATALOG },
      ...(liked.length > 1 ? [{ label: "Liked songs", tracks: liked }] : []),
      ...PLAYLISTS.map((p) => ({ label: p.name, tracks: p.tracks })),
    ];
  }, [likes]);

  const live = engine.live();
  const track = s.decks[live].track;
  if (s.remix.on && track) return <OnAir track={track} side={live} />;

  return (
    <div className="screen remix">
      <h1>Remix</h1>
      <p className="remix-lead">Only the best part of every song, mixed non-stop. Pick what to mix.</p>
      <div className="sources">
        {sources.map((x) => (
          <button key={x.label} type="button" className="source" onClick={() => void engine.startRemix(x.tracks, x.label)}>
            <Art track={x.tracks[0]} />
            <span>
              <b>{x.label}</b>
              <small>{x.tracks.length} songs</small>
            </span>
            <PlayIcon />
          </button>
        ))}
      </div>
      <div className="remix-opts">
        {LENGTHS.map((n) => (
          <button
            key={n}
            type="button"
            className={`chip ${s.remix.segLen === n ? "on" : ""}`}
            aria-pressed={s.remix.segLen === n}
            onClick={() => engine.setRemixOptions({ segLen: n })}
          >
            {n} s each
          </button>
        ))}
        <button
          type="button"
          className={`chip ${s.remix.fx ? "on" : ""}`}
          aria-pressed={s.remix.fx}
          onClick={() => engine.setRemixOptions({ fx: !s.remix.fx })}
        >
          Drop sounds
        </button>
      </div>
      <section className="section">
        <SectionHead title="DJ remixes" />
        <div className="carousel">
          {REMIXES.map((t) => (
            <TrackCard key={t.id} track={t} list={REMIXES} from="DJ remixes" />
          ))}
        </div>
      </section>
    </div>
  );
}

export default memo(RemixScreen);

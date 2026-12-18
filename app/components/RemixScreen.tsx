"use client";

import { memo, useEffect, useMemo, useState } from "react";
import { CATALOG, PLAYLISTS, REMIXES, TRACK_BY_ID, thumb, type Track } from "../lib/catalog";
import { getEngine, useEngine, type Side } from "../lib/engine";
import { fetchLyrics, lyricShift, type LyricsData } from "../lib/lyrics";
import { useActiveLine } from "../lib/useActiveLine";
import { useArtColor } from "../lib/useArtColor";
import { Seg } from "./RemixControls";
import { Scene } from "./Scene";
import { SectionHead, TrackCard } from "./ui";

type Source = { id: string; label: string; tracks: Track[] };

function useSources(likes: string[]): Source[] {
  return useMemo(() => {
    const liked = likes.map((id) => TRACK_BY_ID.get(id)).filter((t): t is Track => !!t);
    const list: Source[] = [
      { id: "all", label: "Everything", tracks: CATALOG },
      { id: "ne", label: "नेपाली", tracks: CATALOG.filter((t) => t.lang === "ne") },
      { id: "hi", label: "हिन्दी", tracks: CATALOG.filter((t) => t.lang === "hi") },
      { id: "en", label: "English", tracks: CATALOG.filter((t) => t.lang === "en") },
      ...PLAYLISTS.map((p) => ({ id: `pl-${p.id}`, label: p.name, tracks: p.tracks })),
    ];
    if (liked.length >= 3) list.push({ id: "liked", label: "Liked", tracks: liked });
    if (REMIXES.length) list.push({ id: "remixes", label: "Remix tracks", tracks: REMIXES });
    return list;
  }, [likes]);
}

const SEGMENTS = [30, 45, 60];

/** Time left until the next song drops, and how far through this one we are. */
function useDrop() {
  const engine = getEngine();
  const s = useEngine(true);
  const r = s.remix;
  const live = engine.live();
  const end = r.ends[live];
  const left = r.on && end != null ? Math.min(r.segLen, Math.max(0, end - s.decks[live].time)) : null;
  return { left, done: left != null ? 1 - left / r.segLen : 0 };
}

/** The line being sung, one word at a time, each slamming in on its turn. */
function Kinetic({ side, track }: { side: Side; track: Track }) {
  const deck = useEngine(true).decks[side];
  const [got, setGot] = useState<{ id: string; data: LyricsData | null } | null>(null);
  useEffect(() => {
    let on = true;
    void fetchLyrics(track).then((data) => on && setGot({ id: track.id, data }));
    return () => {
      on = false;
    };
  }, [track]);
  const data = got?.id === track.id ? got.data : null;
  const lines = data?.lines;
  const offset = lyricShift(track, data, deck.duration);
  const i = useActiveLine(lines, deck.time, offset, deck.playing, deck.rate);
  const line = lines?.[i];
  const sung = line && line.text !== "♪" ? line.text : null;
  const words = (sung ?? track.title).split(/\s+/).slice(0, 12);
  // Spread the words over the time the line is really sung.
  const room = sung ? Math.min(0.42 * words.length, ((lines?.[i + 1]?.time ?? line!.time + 3) - line!.time) * 0.7) : 0.4;
  const size = words.join(" ").length;
  return (
    <>
      <i className="kick" key={`k-${track.id}-${i}`} />
      <p
        className={`kinetic ${size > 34 ? "small" : size > 16 ? "mid" : ""}`}
        key={`${track.id}-${sung ? i : "title"}`}
      >
        {words.map((w, k) => (
          <span key={k} style={{ animationDelay: `${((room * k) / words.length).toFixed(2)}s` }}>
            {w}
          </span>
        ))}
      </p>
    </>
  );
}

function Countdown() {
  const { left } = useDrop();
  const n = left != null ? Math.ceil(left) : null;
  return (
    <div className={`count ${n != null && n <= 5 ? "hot" : ""}`}>
      <small>Drop in</small>
      <b key={n != null && n <= 5 ? n : "n"}>{n ?? "–"}</b>
    </div>
  );
}

function DropBar() {
  const { done } = useDrop();
  return (
    <div className="drop-bar" aria-hidden="true">
      <i style={{ transform: `scaleX(${done})` }} />
    </div>
  );
}

function RemixScreen({ likes }: { likes: string[] }) {
  const engine = getEngine();
  const s = useEngine();
  const sources = useSources(likes);
  const [src, setSrc] = useState("all");
  const source = sources.find((x) => x.id === src) ?? sources[0];
  const r = s.remix;
  const deck = s.decks[engine.live()];
  const live = engine.live();
  const track = r.on ? deck.track : null;
  const hue = useArtColor(track ? thumb(track) : null);
  const other = live === 0 ? 1 : 0;
  const next = r.on && r.ends[other] != null ? s.decks[other].track : null;

  const remixRails = useMemo(
    () =>
      (["ne", "hi", "en"] as const)
        .map((l) => ({
          l,
          title: l === "ne" ? "नेपाली DJ Remix" : l === "hi" ? "Bollywood DJ Remix" : "Club Remixes",
          tracks: REMIXES.filter((t) => t.lang === l),
        }))
        .filter((x) => x.tracks.length),
    []
  );

  return (
    <div className="screen remix">
      <header className="mix-head">
        <h1>What are we mixing?</h1>
        <p>Every song drops straight into its hook.</p>
        <button type="button" className="mix-start" onClick={() => void engine.startRemix(source.tracks, source.label)}>
          Start the party <span aria-hidden="true">→</span>
        </button>
      </header>

      <div className="blocks">
        {sources.map((x, i) => (
          <button
            key={x.id}
            type="button"
            className={`block ${source.id === x.id ? "on" : ""}`}
            style={{ animationDelay: `${i * 45}ms` }}
            aria-pressed={source.id === x.id}
            onClick={() => setSrc(x.id)}
          >
            <b>{x.label}</b>
            <span>{x.tracks.length} songs</span>
          </button>
        ))}
      </div>

      <div className="remix-opts">
        <div className="opt">
          <span>Each song plays</span>
          <Seg
            options={SEGMENTS.map((n) => ({ id: n, label: `${n}s` }))}
            value={r.segLen}
            onChange={(n) => engine.setRemixOptions({ segLen: n })}
          />
        </div>
        <div className="opt">
          <span>Drop sounds</span>
          <button
            type="button"
            className={`switch ${r.fx ? "on" : ""}`}
            role="switch"
            aria-checked={r.fx}
            aria-label="Drop sounds"
            onClick={() => engine.setRemixOptions({ fx: !r.fx })}
          >
            <i />
          </button>
        </div>
      </div>

      {track && (
        <section className={`party ${deck.playing ? "" : "held"}`} style={{ "--h": hue.h } as React.CSSProperties}>
          <Scene track={track} n={r.count} />
          <div className="party-top">
            <span className="party-n">Song {r.count}</span>
            <Countdown />
          </div>
          <Kinetic side={live} track={track} />
          <div className="party-foot">
            <div className="party-title" key={track.id}>
              <b>{track.title}</b>
              <span>{track.artist}</span>
            </div>
            <DropBar />
            <div className="party-actions">
              <button type="button" className="mix-start" onClick={() => engine.next()}>
                Drop it
              </button>
              <button type="button" className="party-stop" onClick={() => engine.stopRemix()}>
                Stop
              </button>
              {next && <span className="party-next">Next: {next.title}</span>}
            </div>
          </div>
          {r.count > 1 && (
            <div className="wipe" key={r.flash} aria-hidden="true">
              {[0, 1, 2, 3, 4].map((k) => (
                <i key={k} style={{ animationDelay: `${k * 45}ms` }} />
              ))}
            </div>
          )}
        </section>
      )}

      {remixRails.map((rail) => (
        <section className="section" key={rail.l}>
          <SectionHead title={rail.title} sub="DJ remix uploads" />
          <div className="carousel">
            {rail.tracks.map((t) => (
              <TrackCard key={t.id} track={t} list={rail.tracks} from={rail.title} />
            ))}
          </div>
        </section>
      ))}
    </div>
  );
}

export default memo(RemixScreen);

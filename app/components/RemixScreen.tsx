"use client";

import { memo, useMemo, useState, useSyncExternalStore } from "react";
import { CATALOG, PLAYLISTS, REMIXES, TRACK_BY_ID, thumb, type Track } from "../lib/catalog";
import { getEngine, type EngineState } from "../lib/engine";
import { beatStore } from "../lib/sfx";
import { BeatCard, FxPads, Visualizer } from "./RemixControls";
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

// Deterministic "random" so the party layout is stable between renders.
const rnd = (i: number, salt: number) => {
  const x = Math.sin(i * 127.1 + salt * 311.7) * 43758.5453;
  return x - Math.floor(x);
};
const PARTY_COLORS = ["#ff1fa9", "#00e5ff", "#76ff03", "#ffea00", "#ff6d00", "#b388ff"];
const CONFETTI = Array.from({ length: 46 }, (_, i) => ({
  x: rnd(i, 1) * 100,
  delay: rnd(i, 2) * 0.5,
  dur: 1.6 + rnd(i, 3) * 1.6,
  spin: (rnd(i, 4) - 0.5) * 1440,
  drift: (rnd(i, 5) - 0.5) * 160,
  color: PARTY_COLORS[i % PARTY_COLORS.length],
  w: 6 + rnd(i, 6) * 6,
  round: i % 4 === 0,
}));
const HANDS = Array.from({ length: 18 }, (_, i) => ({
  x: (i / 17) * 100 + (rnd(i, 7) - 0.5) * 4,
  h: 70 + rnd(i, 8) * 60,
  delay: rnd(i, 9) * 0.4,
  tilt: (rnd(i, 10) - 0.5) * 24,
}));
const BALL_SPOTS = Array.from({ length: 14 }, (_, i) => ({
  x: rnd(i, 11) * 100,
  y: rnd(i, 12) * 70,
  color: PARTY_COLORS[i % PARTY_COLORS.length],
  delay: rnd(i, 13) * -6,
}));

function RemixScreen({ s, likes }: { s: EngineState; likes: string[] }) {
  const engine = getEngine();
  const sources = useSources(likes);
  const [src, setSrc] = useState("all");
  const source = sources.find((x) => x.id === src) ?? sources[0];
  const r = s.remix;
  const live = engine.live();
  const deck = s.decks[live];
  const playing = deck.playing;
  const end = r.ends[live];
  const left = r.on && end != null ? Math.min(r.segLen, Math.max(0, end - deck.time)) : null;
  const pct = left != null ? 1 - Math.min(1, left / r.segLen) : 0;
  const C = 2 * Math.PI * 118;
  const beat = useSyncExternalStore(beatStore.subscribe, beatStore.get, beatStore.server);
  // Beat-synced visuals follow the beat layer; otherwise a steady 120 BPM.
  const beatMs = Math.round(60000 / (beat.on ? beat.bpm : 120));
  const pulse = beat.on ? beat.beat % 2 : -1;
  const downbeat = beat.on && beat.beat % 4 === 0;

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
    <div
      className={`screen remix ${r.on ? "live" : ""} ${playing ? "playing" : ""} ${beat.on ? "beat-on" : ""}`}
      data-pulse={pulse}
      data-drop={r.count % 2}
      style={{ "--beat": `${beatMs}ms` } as React.CSSProperties}
    >
      <div className="club" aria-hidden="true">
        <div className="wash" />
        <div className="spots">
          <i />
          <i />
          <i />
        </div>
        <div className="disco">
          <div className="disco-string" />
          <div className="disco-ball" />
        </div>
        <div className="ball-spots">
          {BALL_SPOTS.map((b, i) => (
            <i
              key={i}
              style={{ left: `${b.x}%`, top: `${b.y}%`, background: b.color, animationDelay: `${b.delay}s` } as React.CSSProperties}
            />
          ))}
        </div>
        <div className="lasers">
          {Array.from({ length: 9 }, (_, i) => (
            <i key={i} style={{ "--i": i } as React.CSSProperties} />
          ))}
        </div>
        <div className="haze" />
        <div key={r.flash} className="strobe" />
        {downbeat && <div key={`kick-${beat.beat}`} className="kick-flash" />}
        {r.on && r.count > 1 && (
          <div key={`cf-${r.flash}`} className="confetti">
            {CONFETTI.map((c, i) => (
              <i
                key={i}
                style={
                  {
                    left: `${c.x}%`,
                    width: c.w,
                    height: c.round ? c.w : c.w * 1.8,
                    borderRadius: c.round ? "50%" : 2,
                    background: c.color,
                    animationDelay: `${c.delay}s`,
                    animationDuration: `${c.dur}s`,
                    "--spin": `${c.spin}deg`,
                    "--drift": `${c.drift}px`,
                  } as React.CSSProperties
                }
              />
            ))}
          </div>
        )}
        <div className="crowd">
          {HANDS.map((h, i) => (
            <i
              key={i}
              style={{ left: `${h.x}%`, height: h.h, animationDelay: `${h.delay}s`, "--tilt": `${h.tilt}deg` } as React.CSSProperties}
            />
          ))}
        </div>
      </div>

      <div className="remix-hero">
        <div className="remix-title">
          <span className="remix-kicker">{r.on ? `● LIVE · ${r.source}` : "DJ REMIX"}</span>
          <h1 data-text={r.on ? "PARTY MODE" : "Auto Remix"}>{r.on ? "PARTY MODE" : "Auto Remix"}</h1>
          <p>
            {r.on
              ? `Track #${r.count} · one non-stop beat${beat.on ? ` at ${beat.bpm} BPM` : ""} · every song drops on the one`
              : "The hook of every song back to back, riding one non-stop beat. Each song drops right on the downbeat, with risers, booms and air horns."}
          </p>
        </div>

        <button
          type="button"
          className={`big-remix ${r.on ? "on" : ""}`}
          onClick={() => (r.on ? engine.stopRemix() : void engine.startRemix(source.tracks, source.label))}
          aria-label={r.on ? "Stop Auto Remix" : "Start Auto Remix"}
        >
          <svg viewBox="0 0 260 260" className="remix-ring">
            <circle cx="130" cy="130" r="118" className="ring-bg" />
            {r.on && <circle cx="130" cy="130" r="118" className="ring-fg" strokeDasharray={C} strokeDashoffset={C * (1 - pct)} />}
          </svg>
          <span className="big-core">
            {r.on && deck.track ? (
              <>
                {/* eslint-disable-next-line @next/next/no-img-element */}
                <img src={thumb(deck.track, "hq")} alt="" className={playing ? "spin" : ""} />
                <span className="core-text">
                  <b>{left != null ? Math.ceil(left) : "–"}</b>
                  <small>DROP IN</small>
                </span>
              </>
            ) : (
              <span className="core-text">
                <b>▶</b>
                <small>AUTO REMIX</small>
              </span>
            )}
          </span>
        </button>

        {r.on && deck.track && (
          <div className="remix-now">
            <b>{deck.track.title}</b>
            <span>{deck.track.artist}</span>
            <button type="button" className="pill" onClick={() => engine.next()}>
              Drop next now
            </button>
          </div>
        )}

        <Visualizer playing={playing} bars={40} />
      </div>

      <div className="remix-opts">
        <div className="opt">
          <span>Mix from</span>
          <div className="chips">
            {sources.map((x) => (
              <button key={x.id} type="button" className={`chip ${src === x.id ? "on" : ""}`} onClick={() => setSrc(x.id)}>
                {x.label} <small>{x.tracks.length}</small>
              </button>
            ))}
          </div>
        </div>
        <div className="opt-row">
          <div className="opt">
            <span>Each song plays</span>
            <div className="seg">
              {SEGMENTS.map((n) => (
                <button key={n} type="button" className={r.segLen === n ? "on" : ""} onClick={() => engine.setRemixOptions({ segLen: n })}>
                  {n}s
                </button>
              ))}
            </div>
          </div>
          <div className="opt">
            <span>Transition FX</span>
            <button
              type="button"
              className={`switch ${r.fx ? "on" : ""}`}
              role="switch"
              aria-checked={r.fx}
              onClick={() => engine.setRemixOptions({ fx: !r.fx })}
            >
              <i />
            </button>
          </div>
        </div>
      </div>

      <section className="section">
        <SectionHead title="FX pads" sub="Hit them over any song · keys Q W E R T" />
        <FxPads />
      </section>

      <section className="section">
        <BeatCard />
      </section>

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

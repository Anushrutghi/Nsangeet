"use client";

import { memo, useEffect, useState } from "react";
import { type Track } from "../lib/catalog";
import { fetchLyrics, type LyricsData } from "../lib/lyrics";

// Animated backgrounds. What a song is about (its title, then its words) picks
// the picture; everything else gets its own abstract one. Each layer moves by
// transform only.

const ABSTRACT = ["rays", "rings", "ticker", "slabs", "tunnel", "orbits", "stripes", "tiles", "levels"] as const;
const THEMES = {
  rain: /\b(rain\w*|umbrella|bars[ae]\w*|ba+ri?sh\w*|barsha|badal|megh|jhari)\b|बारिश|बादल|वर्षा|झरी/giu,
  waves: /\b(ocean|sea|river|waves?|water|swim\w*|beach|coast|samundar|dariya|nadi|khola)\b|समुन्द्र|नदी|खोला/giu,
  fire: /\b(fire|burn\w*|flames?|heat|devil|hell|aag|aago)\b|आगो|आग/giu,
  petals: /\b(flowers?|roses?|garden|phool\w*|phul\w*|ful|gulab\w*|lalupate)\b|फूल|गुलाब/giu,
  stars: /\b(stars?|starboy|sky|nights?|moon|lights?|diamonds?|ta+r[ae]\w*|sitare|cha+nd\w*|ra+t|raat\w*|juneli)\b|तारा|चाँद|चांद|रात|जून/giu,
  sun: /\b(sun|sunflower|sunny|summer\w*|golden|daylight|su+raj|surya|gham)\b|घाम|सूर्य|सूरज/giu,
  hearts: /\b(love\w*|hearts?|kiss\w*|dil|pya+r\w*|ishq\w*|mohabbat|maya|mutu|sanam)\b|माया|मुटु|दिल|प्यार|इश्क/giu,
} as const;

type Theme = keyof typeof THEMES;
export type SceneKind = (typeof ABSTRACT)[number] | Theme;
const NAMES = Object.keys(THEMES) as Theme[];

const hash = (s: string) => {
  let h = 2166136261;
  for (let i = 0; i < s.length; i++) h = Math.imul(h ^ s.charCodeAt(i), 16777619);
  return h >>> 0;
};
const count = (re: RegExp, s: string) => s.match(re)?.length ?? 0;

export function sceneFor(track: Track, data: LyricsData | null): { kind: SceneKind; pace: number } {
  const lines = data?.lines ?? [];
  const words = lines.length ? lines.map((l) => l.text).join(" ") : (data?.plain ?? "");
  // Seconds per lap shrink when the words come fast (rap) and grow for ballads.
  let pace = 1;
  if (lines.length > 8) {
    const span = lines[lines.length - 1].time - lines[0].time;
    const perSec = words.split(/\s+/).length / Math.max(30, span);
    pace = Math.min(1.5, Math.max(0.55, 1.5 / Math.max(0.5, perSec)));
  }
  const byTitle = NAMES.find((n) => count(THEMES[n], track.title));
  if (byTitle) return { kind: byTitle, pace };
  const top = NAMES.map((n) => ({ n, c: count(THEMES[n], words) })).sort((a, b) => b.c - a.c)[0];
  // Nearly every song says "love" somewhere, so that one has to dominate.
  if (top.c >= (top.n === "hearts" ? 9 : 4)) return { kind: top.n, pace };
  return { kind: ABSTRACT[hash(track.id) % ABSTRACT.length], pace };
}

const SHAPES: Partial<Record<SceneKind, string>> = {
  rain: "M12 1c4 7 6 10 6 14a6 6 0 0 1-12 0c0-4 2-7 6-14z",
  fire: "M12 1c1 5 7 7 7 14a7 7 0 0 1-14 0c0-3 2-5 3-7 1 2 2 3 3 3 1-3 0-6 1-10z",
  petals: "M12 2c7 4 8 13 0 20C4 15 5 6 12 2z",
  stars: "m12 1 3.2 7.2 7.8.8-5.9 5.2 1.7 7.8L12 18l-6.8 4 1.7-7.8L1 9l7.8-.8z",
  hearts: "M12 21C5 15.5 2 12 2 8.2 2 5.2 4.3 3 7 3c2 0 3.9 1.1 5 3 1.1-1.9 3-3 5-3 2.7 0 5 2.2 5 5.2 0 3.8-3 7.3-10 12.8z",
};

// Deterministic "random", so a scene never re-lays itself out on re-render.
const rnd = (i: number, salt: number) => {
  const x = Math.sin(i * 127.1 + salt * 311.7) * 43758.5453;
  return x - Math.floor(x);
};
const range = (n: number) => Array.from({ length: n }, (_, i) => i);

function Bits({ kind }: { kind: SceneKind }) {
  const n = kind === "rain" ? 20 : 14;
  return range(n).map((i) => {
    const size = kind === "rain" ? 3 + rnd(i, 1) * 3 : 8 + rnd(i, 1) * 15;
    const lap = kind === "rain" ? 1.3 + rnd(i, 2) * 0.9 : 6 + rnd(i, 2) * 7;
    return (
      <svg
        key={i}
        viewBox="0 0 24 24"
        className={`bit ${i % 3 === 1 ? "alt" : ""}`}
        style={
          {
            left: `${((i + rnd(i, 3) * 0.8) / n) * 100}%`,
            width: `${size}vmax`,
            height: `${size}vmax`,
            "--lap": lap,
            "--at": -rnd(i, 4) * lap,
            "--turn": `${(rnd(i, 5) - 0.5) * 500}deg`,
            "--sway": `${(rnd(i, 6) - 0.5) * 24}vw`,
          } as React.CSSProperties
        }
      >
        <path d={SHAPES[kind]} />
      </svg>
    );
  });
}

const lapse = (k: number) => ({ "--k": k }) as React.CSSProperties;
const WAVE = "M0 40C100 0 200 0 300 40S500 80 600 40 800 0 900 40s200 40 300 0v400H0z";

/** `n` restarts the entrance, e.g. once per drop. */
export const Scene = memo(function Scene({ track, n = 0, className = "" }: { track: Track; n?: number; className?: string }) {
  const [got, setGot] = useState<{ id: string; kind: SceneKind; pace: number } | null>(null);
  useEffect(() => {
    let on = true;
    void fetchLyrics(track).then((data) => on && setGot({ id: track.id, ...sceneFor(track, data) }));
    return () => {
      on = false;
    };
  }, [track]);
  if (got?.id !== track.id) return null;
  const { kind, pace } = got;
  return (
    <div
      className={`scene scene-${kind} ${className}`}
      key={`${track.id}-${n}`}
      style={{ "--pace": pace } as React.CSSProperties}
      aria-hidden="true"
    >
      {kind === "rays" && <i className="rays" />}
      {kind === "sun" && (
        <>
          <i className="rays" />
          <i className="sun" />
        </>
      )}
      {kind === "rings" && range(4).map((k) => <i key={k} className="ring" style={lapse(k)} />)}
      {kind === "tunnel" && range(5).map((k) => <i key={k} className="gate" style={lapse(k)} />)}
      {kind === "ticker" &&
        range(6).map((k) => (
          <span key={k} className="ticker">
            {`${track.title} ✶ `.repeat(8)}
          </span>
        ))}
      {kind === "slabs" && range(5).map((k) => <i key={k} className="slab" style={lapse(k)} />)}
      {kind === "levels" && range(9).map((k) => <i key={k} className="level" style={lapse(k)} />)}
      {kind === "stripes" && <i className="stripes" />}
      {kind === "tiles" && range(24).map((k) => <i key={k} className="tile" style={lapse((k % 4) + Math.floor(k / 4))} />)}
      {kind === "orbits" &&
        range(4).map((k) => (
          <i key={k} className="orbit" style={lapse(k)}>
            <b />
          </i>
        ))}
      {kind === "waves" &&
        range(4).map((k) => (
          <svg key={k} className="wave-layer" viewBox="0 0 1200 440" preserveAspectRatio="none" style={lapse(k)}>
            <path d={WAVE} />
          </svg>
        ))}
      {SHAPES[kind] && <Bits kind={kind} />}
    </div>
  );
});

"use client";

import { memo, useEffect, useMemo, useRef, useState } from "react";
import { type Track } from "../lib/catalog";
import { fetchLyrics, lyricShift, type LyricsData } from "../lib/lyrics";
import { useActiveLine } from "../lib/useActiveLine";

export { fetchLyrics };

type Props = {
  track: Track | null;
  time: number;
  videoDuration: number;
  playing: boolean;
  rate: number;
  /** A tap on a line goes to where it is sung. */
  onSeek: (time: number) => void;
};

function Lyrics({ track, time, videoDuration, playing, rate, onSeek }: Props) {
  const [state, setState] = useState<{
    id: string;
    status: "loading" | "ok" | "missing";
    data: LyricsData | null;
  }>({ id: "", status: "loading", data: null });
  const [nudge, setNudge] = useState<{ id: string; v: number }>({ id: "", v: 0 });
  const boxRef = useRef<HTMLDivElement | null>(null);
  const activeRef = useRef<HTMLButtonElement | null>(null);
  const manualRef = useRef(0);

  useEffect(() => {
    if (!track) return;
    let live = true;
    fetchLyrics(track).then((data) => {
      if (!live) return;
      setState({ id: track.id, status: data ? "ok" : "missing", data });
    });
    return () => {
      live = false;
    };
  }, [track]);

  const current = track && state.id === track.id ? state : null;
  const data = current?.data ?? null;
  const userNudge = track && nudge.id === track.id ? nudge.v : 0;

  // Line the studio-timed lyrics up with the video (intros etc).
  const durSec = Math.round(videoDuration);
  const autoOffset = useMemo(() => (track ? lyricShift(track, data, durSec) : 0), [data, durSec, track]);

  const offset = autoOffset + userNudge;
  const lines = data?.lines;

  const active = useActiveLine(lines, time, offset, playing, rate);

  // Keep the active line centred unless the listener is scrolling.
  useEffect(() => {
    const box = boxRef.current;
    const el = activeRef.current;
    if (!box || !el) return;
    if (Date.now() - manualRef.current < 4000) return;
    const target = el.offsetTop - box.clientHeight / 2 + el.offsetHeight / 2;
    box.scrollTo({ top: Math.max(0, target), behavior: "smooth" });
  }, [active]);

  // Plain lyrics drift with playback progress.
  useEffect(() => {
    const box = boxRef.current;
    if (!box || !data || data.lines.length || videoDuration <= 0) return;
    if (Date.now() - manualRef.current < 4000) return;
    const max = box.scrollHeight - box.clientHeight;
    if (max > 0) box.scrollTop = Math.round((time / videoDuration) * max);
  }, [data, time, videoDuration]);

  const markManual = () => {
    manualRef.current = Date.now();
  };

  const setOffset = (d: number) => {
    if (!track) return;
    setNudge({ id: track.id, v: Math.round((userNudge + d) * 10) / 10 });
  };

  return (
    <section className="panel lyrics">
      <header className="panel-head">
        {lines && lines.length > 0 && (
          <div className="sync-nudge" title="Shift lyric timing">
            <button type="button" onClick={() => setOffset(-0.5)} aria-label="Lyrics earlier">
              −
            </button>
            <span>{userNudge > 0 ? `+${userNudge}` : userNudge}s</span>
            <button type="button" onClick={() => setOffset(0.5)} aria-label="Lyrics later">
              +
            </button>
          </div>
        )}
      </header>
      <div
        className="lyrics-scroll"
        ref={boxRef}
        onWheel={markManual}
        onTouchStart={markManual}
      >
        {!track && <div className="lyrics-empty">♪</div>}
        {track && !current && <div className="lyrics-empty">Finding lyrics…</div>}
        {current?.status === "missing" && (
          <div className="lyrics-empty">No lyrics for this song</div>
        )}
        {lines && lines.length > 0 &&
          lines.map((l, i) => (
            <button
              key={`${current?.id}-${i}`}
              type="button"
              ref={i === active ? activeRef : undefined}
              className={`lyric ${i === active ? "on" : i < active ? "past" : ""}`}
              onClick={() => {
                manualRef.current = 0;
                onSeek(Math.max(0, l.time + offset));
              }}
            >
              {l.text}
            </button>
          ))}
        {data && !data.lines.length &&
          (data.plain || "Lyrics unavailable").split("\n").map((l, i) => (
            <div
              key={`${current?.id}-${i}`}
              className="lyric plain"
            >
              {l || "\u00a0"}
            </div>
          ))}
      </div>
    </section>
  );
}

export default memo(Lyrics);

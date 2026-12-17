"use client";

import { memo, useEffect, useMemo, useRef, useState } from "react";
import { type Track } from "../lib/catalog";
import { fetchLyrics, lyricShift, type LyricsData } from "../lib/lyrics";

export { fetchLyrics };

type Props = {
  track: Track | null;
  time: number;
  videoDuration: number;
  deckLabel: string;
};

function Lyrics({ track, time, videoDuration, deckLabel }: Props) {
  const [state, setState] = useState<{
    id: string;
    status: "loading" | "ok" | "missing";
    data: LyricsData | null;
  }>({ id: "", status: "loading", data: null });
  const [nudge, setNudge] = useState<{ id: string; v: number }>({ id: "", v: 0 });
  const boxRef = useRef<HTMLDivElement | null>(null);
  const activeRef = useRef<HTMLDivElement | null>(null);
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

  const active = useMemo(() => {
    if (!lines?.length) return -1;
    // Binary search for the last line whose time has passed.
    let lo = 0;
    let hi = lines.length - 1;
    let ans = -1;
    const t = time - offset;
    while (lo <= hi) {
      const mid = (lo + hi) >> 1;
      if (lines[mid].time <= t) {
        ans = mid;
        lo = mid + 1;
      } else hi = mid - 1;
    }
    return ans;
  }, [lines, time, offset]);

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
        <div>
          <div className="panel-title">Lyrics · गीत</div>
          <div className="panel-sub swap-text" key={track?.id ?? "none"}>
            {track ? (
              <>
                <span className="deck-chip">{deckLabel}</span> {track.title} — {track.artist}
              </>
            ) : (
              "Load a track to see lyrics"
            )}
          </div>
        </div>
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
          <div className="lyrics-empty">No lyrics found for this one — enjoy the beat ♪</div>
        )}
        {lines && lines.length > 0 &&
          lines.map((l, i) => (
            <div
              key={`${current?.id}-${i}`}
              ref={i === active ? activeRef : undefined}
              className={`lyric ${i === active ? "on" : i < active ? "past" : ""}`}
              style={{ "--i": Math.min(i, 12) } as React.CSSProperties}
            >
              {l.text}
            </div>
          ))}
        {data && !data.lines.length &&
          (data.plain || "Lyrics unavailable").split("\n").map((l, i) => (
            <div
              key={`${current?.id}-${i}`}
              className="lyric plain"
              style={{ "--i": Math.min(i, 12) } as React.CSSProperties}
            >
              {l || "\u00a0"}
            </div>
          ))}
      </div>
    </section>
  );
}

export default memo(Lyrics);

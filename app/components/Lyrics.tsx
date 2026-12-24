"use client";

import { memo, useCallback, useEffect, useMemo, useRef, useState, useSyncExternalStore } from "react";
import { getEngine, useEngine, type Side } from "../lib/engine";
import { fetchLyrics, lyricShift, type LyricsData } from "../lib/lyrics";
import { useActiveLine } from "../lib/useActiveLine";
import { setNudge, userStore } from "../lib/userdata";

/** Moves the words 0.1 s for each tap, and on and on while it is held. */
function Nudge({ by, id, label, children }: { by: number; id: string; label: string; children: string }) {
  const timer = useRef(0);
  const held = useRef(false);
  const move = () => setNudge(id, (userStore.get().nudges[id] ?? 0) + by);
  const stop = () => window.clearInterval(timer.current);
  useEffect(() => () => window.clearInterval(timer.current), []);
  return (
    <button
      type="button"
      aria-label={label}
      onPointerDown={() => {
        held.current = false;
        stop();
        const from = Date.now();
        timer.current = window.setInterval(() => {
          if (Date.now() - from < 450) return;
          held.current = true;
          move();
        }, 90);
      }}
      onPointerUp={stop}
      onPointerLeave={stop}
      onPointerCancel={stop}
      onClick={() => {
        // The hold already moved them.
        if (!held.current) move();
        held.current = false;
      }}
    >
      {children}
    </button>
  );
}

/** The words of the song on a deck. It only works while it is `on` screen. */
function Lyrics({ side, on = true }: { side: Side; on?: boolean }) {
  const { track, duration, playing, rate } = useEngine().decks[side];
  const nudges = useSyncExternalStore(userStore.subscribe, userStore.get, userStore.server).nudges;
  const [state, setState] = useState<{ id: string; status: "ok" | "missing"; data: LyricsData | null }>({ id: "", status: "missing", data: null });
  const boxRef = useRef<HTMLDivElement | null>(null);
  const activeRef = useRef<HTMLButtonElement | null>(null);
  const manualRef = useRef(0);

  useEffect(() => {
    if (!track) return;
    let live = true;
    fetchLyrics(track).then((data) => {
      if (live) setState({ id: track.id, status: data ? "ok" : "missing", data });
    });
    return () => {
      live = false;
    };
  }, [track]);

  const current = track && state.id === track.id ? state : null;
  const data = current?.data ?? null;
  const lines = data?.lines;
  const nudge = track ? (nudges[track.id] ?? 0) : 0;
  // Line the studio-timed lyrics up with the video (intros etc).
  const offset = useMemo(() => (track ? lyricShift(track, data, duration) : 0), [data, duration, track]) + nudge;
  const now = useCallback(() => getEngine().now(side), [side]);
  const active = useActiveLine(lines, now, offset, playing, rate, on);

  // Keep the active line centred unless the listener is scrolling.
  useEffect(() => {
    const box = boxRef.current;
    const el = activeRef.current;
    if (!on || !box || !el) return;
    if (Date.now() - manualRef.current < 4000) return;
    const target = el.offsetTop - box.clientHeight / 2 + el.offsetHeight / 2;
    const calm = document.documentElement.dataset.motion === "false";
    box.scrollTo({ top: Math.max(0, target), behavior: calm ? "instant" : "smooth" });
  }, [active, on]);

  // Words without times drift along with the song.
  const plain = !!data && !data.lines.length;
  useEffect(() => {
    if (!on || !plain || duration <= 0) return;
    const drift = () => {
      const box = boxRef.current;
      if (!box || Date.now() - manualRef.current < 4000) return;
      const max = box.scrollHeight - box.clientHeight;
      if (max > 0) box.scrollTop = Math.round((now() / duration) * max);
    };
    drift();
    if (!playing) return;
    const timer = window.setInterval(drift, 250);
    return () => window.clearInterval(timer);
  }, [on, plain, duration, now, playing]);

  const markManual = () => {
    manualRef.current = Date.now();
  };

  return (
    <section className="panel lyrics">
      <header className="panel-head">
        {track && lines && lines.length > 0 && (
          <div className="sync-nudge" title="Shift lyric timing. WUBZ remembers it for this song">
            <Nudge id={track.id} by={-0.1} label="Lyrics earlier">
              −
            </Nudge>
            <span>
              {nudge > 0 ? "+" : ""}
              {nudge.toFixed(1)}s
            </span>
            <Nudge id={track.id} by={0.1} label="Lyrics later">
              +
            </Nudge>
          </div>
        )}
      </header>
      <div className="lyrics-scroll" ref={boxRef} onWheel={markManual} onTouchStart={markManual}>
        {!track && <div className="lyrics-empty">♪</div>}
        {track && !current && <div className="lyrics-empty">Finding lyrics…</div>}
        {current?.status === "missing" && <div className="lyrics-empty">No lyrics for this song</div>}
        {lines?.map((l, i) => (
          <button
            key={`${current?.id}-${i}`}
            type="button"
            ref={i === active ? activeRef : undefined}
            className={`lyric ${i === active ? "on" : ""}`}
            onClick={() => {
              manualRef.current = 0;
              getEngine().seek(side, Math.max(0, l.time + offset));
            }}
          >
            {l.text}
          </button>
        ))}
        {plain &&
          (data.plain || "Lyrics unavailable").split("\n").map((l, i) => (
            <div key={`${current?.id}-${i}`} className="lyric plain">
              {l || "\u00a0"}
            </div>
          ))}
      </div>
    </section>
  );
}

export default memo(Lyrics);

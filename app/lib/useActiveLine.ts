"use client";

import { useEffect, useState } from "react";
import { lineAt, untilNext, type Line } from "./timing";

/**
 * Index of the lyric line being sung, or -1. Reads the player's own clock when the
 * next line is due instead of waiting for a tick, and looks again twice a second,
 * so seeking, buffering and speed changes are followed too.
 */
export function useActiveLine(lines: Line[] | undefined, now: () => number, offset: number, playing: boolean, rate: number, on: boolean): number {
  const [active, setActive] = useState(-1);
  useEffect(() => {
    if (!on || !lines?.length) return;
    let timer = 0;
    const look = () => {
      const t = now() - offset;
      const i = lineAt(lines, t);
      setActive(i);
      timer = window.setTimeout(look, playing ? untilNext(lines, i, t, rate) : 250);
    };
    look();
    return () => window.clearTimeout(timer);
  }, [lines, now, offset, playing, rate, on]);
  return lines?.length ? Math.min(active, lines.length - 1) : -1;
}

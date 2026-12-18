"use client";

import { useEffect, useMemo, useState } from "react";
import type { Line } from "./lyrics";

/**
 * Index of the lyric line being sung. The deck clock only updates 4×/s, so the
 * next line gets its own timer and appears when it is due, not a tick late.
 */
export function useActiveLine(
  lines: Line[] | undefined,
  time: number,
  offset: number,
  playing: boolean,
  rate = 1,
): number {
  const [ahead, setAhead] = useState<{ i: number; from: number } | null>(null);
  const now = useMemo(() => {
    if (!lines?.length) return -1;
    let lo = 0;
    let hi = lines.length - 1;
    let ans = -1;
    while (lo <= hi) {
      const mid = (lo + hi) >> 1;
      if (lines[mid].time <= time - offset) {
        ans = mid;
        lo = mid + 1;
      } else hi = mid - 1;
    }
    return ans;
  }, [lines, time, offset]);

  useEffect(() => {
    const next = lines?.[now + 1];
    if (!next || !playing) return;
    const wait = (next.time + offset - time) / (rate || 1);
    if (wait > 0.4) return;
    const id = window.setTimeout(() => setAhead({ i: now + 1, from: time }), Math.max(0, wait * 1000));
    return () => window.clearTimeout(id);
  }, [lines, now, time, offset, playing, rate]);

  // Ignore a stale head start, e.g. after seeking back.
  return ahead && ahead.i === now + 1 && time >= ahead.from && time - ahead.from < 0.8 ? ahead.i : now;
}

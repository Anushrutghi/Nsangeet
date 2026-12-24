"use client";

import { memo, useEffect, useRef } from "react";

const SMALL = [6, 4] as const;
const MID = [24, 16] as const;
const LARGE = [96, 64] as const;

/**
 * The cover's colors, spread over the screen. A tiny picture drawn large is already a
 * blur, so the browser has nothing to blur by itself: a live 70px blur over the whole
 * screen is the most expensive thing a slow phone can be asked for.
 */
function Ambient({ src }: { src: string }) {
  const ref = useRef<HTMLCanvasElement>(null);
  useEffect(() => {
    const img = new Image();
    img.decoding = "async";
    let live = true;
    img.onload = () => {
      const to = ref.current?.getContext("2d");
      if (!live || !to) return;
      // Down to a few dots, then up in steps, which rounds them off.
      let from: CanvasImageSource = img;
      for (const [w, h] of [SMALL, MID]) {
        const step = document.createElement("canvas");
        step.width = w;
        step.height = h;
        const c = step.getContext("2d");
        if (!c) return;
        c.imageSmoothingQuality = "high";
        c.drawImage(from, 0, 0, w, h);
        from = step;
      }
      to.imageSmoothingQuality = "high";
      to.drawImage(from, 0, 0, ...LARGE);
    };
    img.src = src;
    return () => {
      live = false;
    };
  }, [src]);
  return <canvas ref={ref} className="ambient" width={LARGE[0]} height={LARGE[1]} aria-hidden="true" />;
}

export default memo(Ambient);

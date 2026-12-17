"use client";

import { useEffect, useState } from "react";

export type Hue = { h: number; s: number };

const FALLBACK: Hue = { h: 265, s: 45 };
const cache = new Map<string, Hue>();

function extract(img: HTMLImageElement): Hue {
  const c = document.createElement("canvas");
  c.width = c.height = 24;
  const ctx = c.getContext("2d", { willReadFrequently: true });
  if (!ctx) return FALLBACK;
  ctx.drawImage(img, 0, 0, 24, 24);
  const px = ctx.getImageData(0, 0, 24, 24).data;
  // Average the colourful pixels (skip near-black/white/grey), weighted
  // by saturation so the dominant vivid colour wins.
  let r = 0, g = 0, b = 0, w = 0;
  for (let i = 0; i < px.length; i += 4) {
    const R = px[i], G = px[i + 1], B = px[i + 2];
    const max = Math.max(R, G, B), min = Math.min(R, G, B);
    const sat = max === 0 ? 0 : (max - min) / max;
    if (max < 40 || (min > 225) || sat < 0.15) continue;
    const wt = sat * sat;
    r += R * wt; g += G * wt; b += B * wt; w += wt;
  }
  if (w === 0) return FALLBACK;
  r /= w * 255; g /= w * 255; b /= w * 255;
  const max = Math.max(r, g, b), min = Math.min(r, g, b);
  const d = max - min;
  let h = 0;
  if (d) {
    if (max === r) h = ((g - b) / d) % 6;
    else if (max === g) h = (b - r) / d + 2;
    else h = (r - g) / d + 4;
  }
  h = Math.round((h * 60 + 360) % 360);
  const l = (max + min) / 2;
  const s = d === 0 ? 0 : d / (1 - Math.abs(2 * l - 1));
  return { h, s: Math.round(Math.min(85, Math.max(30, s * 100))) };
}

/** Dominant hue of an artwork image (YouTube thumbnails allow CORS). */
export function useArtColor(url: string | null): Hue {
  const [state, setState] = useState<{ url: string; hue: Hue } | null>(null);

  useEffect(() => {
    if (!url) return;
    let live = true;
    const hit = cache.get(url);
    if (hit) {
      Promise.resolve().then(() => live && setState({ url, hue: hit }));
      return () => {
        live = false;
      };
    }
    const img = new Image();
    img.crossOrigin = "anonymous";
    img.decoding = "async";
    img.onload = () => {
      let hue = FALLBACK;
      try {
        hue = extract(img);
      } catch {}
      cache.set(url, hue);
      if (live) setState({ url, hue });
    };
    img.src = url;
    return () => {
      live = false;
    };
  }, [url]);

  return state && state.url === url ? state.hue : (state?.hue ?? FALLBACK);
}

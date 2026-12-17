#!/usr/bin/env node
// Finds popular, embeddable DJ remix uploads for the Remix section and
// writes app/data/remixes.json. Remixes have no synced lyrics.
//
//   node scripts/build-remixes.mjs

import { writeFile } from "node:fs/promises";
import path from "node:path";
import { fileURLToPath } from "node:url";

const ROOT = path.resolve(path.dirname(fileURLToPath(import.meta.url)), "..");
const OUT = path.join(ROOT, "app/data/remixes.json");
const UA =
  "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124 Safari/537.36";
const PER_LANG = 18;

const QUERIES = {
  ne: [
    "nepali dj remix song",
    "nepali remix song dj",
    "nepali lok dohori dj remix",
    "sajjan raj vaidya remix",
    "sushant kc remix",
    "nepali trending song remix",
  ],
  hi: [
    "bollywood dj remix song",
    "bollywood party remix",
    "arijit singh remix dj",
    "bollywood mashup remix",
    "hindi song dj remix club",
  ],
  en: [
    "official remix edm",
    "calvin harris remix official",
    "david guetta remix official audio",
    "kygo remix official",
    "the weeknd remix official",
    "alan walker remix",
  ],
};

const SKIP = /\b(slowed|reverb|lofi|lo-fi|8d|nightcore|sped up|speed up|1 hour|nonstop|non stop|jukebox|karaoke|reaction|tutorial|status|shorts|ringtone)\b/i;
const NEED = /\b(remix|mix|mashup|edit|bootleg|vip)\b/i;

async function get(url) {
  for (let i = 0; i < 3; i++) {
    try {
      const r = await fetch(url, {
        headers: { "User-Agent": UA, "Accept-Language": "en-US,en;q=0.9" },
        signal: AbortSignal.timeout(12000),
      });
      return r;
    } catch {
      await new Promise((res) => setTimeout(res, 800 * (i + 1)));
    }
  }
  return null;
}

function collect(n, out) {
  if (!n || typeof n !== "object") return;
  if (Array.isArray(n)) return n.forEach((x) => collect(x, out));
  if (n.videoRenderer?.videoId) {
    const v = n.videoRenderer;
    const len = (v.lengthText?.simpleText ?? "").split(":").map(Number).reduce((a, b) => a * 60 + b, 0);
    const views = +(v.viewCountText?.simpleText ?? "0").replace(/[^\d]/g, "") || 0;
    out.push({
      id: v.videoId,
      title: (v.title?.runs ?? []).map((r) => r.text).join(""),
      channel: (v.ownerText?.runs ?? []).map((r) => r.text).join(""),
      seconds: len,
      views,
    });
    return;
  }
  for (const k in n) collect(n[k], out);
}

async function search(q) {
  const r = await get(`https://www.youtube.com/results?search_query=${encodeURIComponent(q)}&sp=EgIQAQ%253D%253D`);
  if (!r?.ok) return [];
  const m = (await r.text()).match(/var ytInitialData = (\{.*?\});<\/script>/s);
  const out = [];
  if (m) {
    try {
      collect(JSON.parse(m[1]), out);
    } catch {}
  }
  return out;
}

async function embeddable(id) {
  const r = await get(`https://www.youtube.com/oembed?url=https://www.youtube.com/watch?v=${id}&format=json`);
  return r?.status === 200;
}

function cleanTitle(t) {
  return t
    .replace(/[\[【][^\]】]*[\]】]/g, "")
    .replace(/\((official|lyrics?|audio|video|full|hd|4k)[^)]*\)/gi, "")
    .replace(/\s*[|｜].*$/, "")
    .replace(/#\S+/g, "")
    .replace(/\s{2,}/g, " ")
    .trim()
    .slice(0, 80);
}

const out = [];
const seen = new Set();
for (const [lang, queries] of Object.entries(QUERIES)) {
  const pool = new Map();
  for (const q of queries) {
    for (const v of await search(q)) {
      if (pool.has(v.id) || seen.has(v.id)) continue;
      if (!NEED.test(v.title) || SKIP.test(v.title)) continue;
      if (v.seconds < 120 || v.seconds > 480) continue;
      pool.set(v.id, v);
    }
    await new Promise((r) => setTimeout(r, 300));
  }
  const ranked = [...pool.values()].sort((a, b) => b.views - a.views);
  let n = 0;
  for (const v of ranked) {
    if (n >= PER_LANG) break;
    if (!(await embeddable(v.id))) continue;
    seen.add(v.id);
    n++;
    out.push({
      id: `rx-${lang}-${v.id}`,
      title: cleanTitle(v.title) || v.title,
      artist: v.channel,
      lang,
      videoIds: [v.id],
      duration: v.seconds,
      lrclibId: null,
      synced: false,
      sync: "none",
      remix: true,
    });
  }
  console.log(`${lang}: ${n} remixes`);
}
await writeFile(OUT, JSON.stringify(out, null, 0).replace(/\},\{/g, "},\n{") + "\n");
console.log(`wrote ${out.length} remixes`);

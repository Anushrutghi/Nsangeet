#!/usr/bin/env node
// Resolves every seed song in scripts/songs.mjs to:
//   • up to 3 embeddable YouTube video IDs (primary + fallbacks)
//   • a LRCLIB record ID (synced lyrics preferred)
// and writes app/data/catalog.json. Resolving offline keeps the player
// instant: no searching happens while you listen.
//
//   node scripts/build-catalog.mjs [--report path.json]

import { writeFile, readFile } from "node:fs/promises";
import { fileURLToPath } from "node:url";
import path from "node:path";
import { NEPALI, HINDI, ENGLISH, WORLD } from "./songs.mjs";
import { PLAYLISTS } from "./playlists.mjs";

const ROOT = path.resolve(path.dirname(fileURLToPath(import.meta.url)), "..");
const OUT = path.join(ROOT, "app/data/catalog.json");
const reportIdx = process.argv.indexOf("--report");
const REPORT = reportIdx > 0 ? process.argv[reportIdx + 1] : null;
const UA =
  "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124 Safari/537.36";

const norm = (s) =>
  s
    .toLowerCase()
    .normalize("NFD")
    .replace(/[\u0300-\u036f]/g, "")
    .replace(/[^\p{L}\p{N}]+/gu, " ")
    .trim();
const slug = (s) => norm(s).replace(/\s+/g, "-");
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

async function get(url, tries = 3) {
  for (let i = 0; i < tries; i++) {
    try {
      const res = await fetch(url, {
        headers: { "User-Agent": UA, "Accept-Language": "en-US,en;q=0.9" },
        signal: AbortSignal.timeout(10000),
      });
      return res;
    } catch {
      await sleep(800 * (i + 1));
    }
  }
  return null;
}

function parseLength(text) {
  if (!text) return 0;
  return text
    .split(":")
    .map(Number)
    .reduce((acc, n) => acc * 60 + n, 0);
}

function collectVideos(node, out) {
  if (!node || typeof node !== "object") return;
  if (Array.isArray(node)) {
    for (const n of node) collectVideos(n, out);
    return;
  }
  if (node.videoRenderer?.videoId) {
    const v = node.videoRenderer;
    out.push({
      id: v.videoId,
      title: (v.title?.runs ?? []).map((r) => r.text).join(""),
      channel: (v.ownerText?.runs ?? []).map((r) => r.text).join(""),
      seconds: parseLength(v.lengthText?.simpleText),
    });
    return;
  }
  for (const k of Object.keys(node)) collectVideos(node[k], out);
}

async function searchYouTube(query) {
  const res = await get(
    `https://www.youtube.com/results?search_query=${encodeURIComponent(query)}&sp=EgIQAQ%253D%253D`
  );
  if (!res?.ok) return [];
  const html = await res.text();
  const m = html.match(/var ytInitialData = (\{.*?\});<\/script>/s);
  if (!m) return [];
  const out = [];
  try {
    collectVideos(JSON.parse(m[1]), out);
  } catch {
    return [];
  }
  return out;
}

const BAD = /\b(cover|karaoke|instrumental|slowed|reverb|8d|lofi|lo fi|nightcore|reaction|remix|mashup|tutorial|piano|guitar lesson|sped up|speed up|teaser|shorts|jukebox|status)\b/;

function scoreVideo(v, title, artist) {
  const t = norm(v.title);
  const c = norm(v.channel);
  const words = norm(title).split(" ").filter((w) => w.length > 1);
  const hit = words.filter((w) => t.includes(w)).length;
  if (words.length && hit / words.length < 0.6) return -100;
  let s = hit * 3;
  const artistWords = norm(artist.split(/&|ft\.?|,/i)[0]).split(" ").filter((w) => w.length > 2);
  if (artistWords.some((w) => t.includes(w) || c.includes(w))) s += 4;
  if (BAD.test(t) && !BAD.test(norm(title))) s -= 20;
  if (/\blive\b/.test(t) && !/live/i.test(title)) s -= 6;
  if (/official/.test(t)) s += 3;
  if (/vevo|records|music|t series|sony|zee|tips|yrf|saregama|topic/.test(c)) s += 2;
  if (v.seconds && (v.seconds < 90 || v.seconds > 600)) s -= 15;
  return s;
}

async function embeddable(id) {
  const res = await get(
    `https://www.youtube.com/oembed?url=${encodeURIComponent(`https://www.youtube.com/watch?v=${id}`)}&format=json`
  );
  return !!res && res.status === 200;
}

async function lrclib(title, artist, seconds) {
  const primaryArtist = artist.split(/&|ft\.?|,/i)[0].trim();
  const urls = [
    `https://lrclib.net/api/search?track_name=${encodeURIComponent(title)}&artist_name=${encodeURIComponent(primaryArtist)}`,
    `https://lrclib.net/api/search?q=${encodeURIComponent(`${primaryArtist} ${title}`)}`,
  ];
  const tn = norm(title).replace(/\s+/g, "");
  const an = norm(primaryArtist).replace(/\s+/g, "");
  let best = null;
  for (const url of urls) {
    const res = await get(url);
    if (!res?.ok) continue;
    let items = [];
    try {
      items = await res.json();
    } catch {
      continue;
    }
    for (const it of items) {
      if (it.instrumental || (!it.syncedLyrics && !it.plainLyrics)) continue;
      const itn = norm(it.trackName ?? "").replace(/\s+/g, "");
      const ian = norm(it.artistName ?? "").replace(/\s+/g, "");
      if (!(itn.includes(tn) || tn.includes(itn))) continue;
      if (!(ian.includes(an) || an.includes(ian))) continue;
      let s = 10;
      if (it.syncedLyrics) s += 10;
      if (seconds && it.duration) s -= Math.min(10, Math.abs(it.duration - seconds) / 6);
      if (/live|remix|acoustic|version/i.test(it.trackName) && !/live|remix|acoustic|version/i.test(title)) s -= 5;
      if (!best || s > best.s) best = { s, id: it.id, synced: !!it.syncedLyrics };
    }
    if (best?.synced) break;
  }
  return best;
}

async function resolve([title, artist, fixedId, fixedLrc], lang) {
  const primaryArtist = artist.split(/&|ft\.?|,/i)[0].trim();
  const langHint = lang === "ne" ? "nepali song" : lang === "hi" ? "song" : "";
  const queries = [
    `${primaryArtist} ${title} official ${lang === "en" ? "audio" : "video"} ${langHint}`.trim(),
    `${primaryArtist} ${title} lyrics ${langHint}`.trim(),
  ];
  const pool = new Map();
  for (const q of queries) {
    for (const v of await searchYouTube(q)) {
      if (!pool.has(v.id)) pool.set(v.id, { ...v, score: scoreVideo(v, title, artist) });
    }
    await sleep(250);
  }
  const ranked = [...pool.values()].filter((v) => v.score > 0).sort((a, b) => b.score - a.score);
  const ids = [];
  let seconds = 0;
  let ytTitle = "";
  if (fixedId) {
    ids.push(fixedId);
    ytTitle = "(fixed)";
  }
  for (const v of ranked) {
    if (ids.length >= 3) break;
    if (ids.includes(v.id)) continue;
    if (await embeddable(v.id)) {
      ids.push(v.id);
      if (!seconds) seconds = v.seconds;
      if (!ytTitle) ytTitle = `${v.title} — ${v.channel}`;
    }
  }
  if (!ids.length) return null;
  const lrc = fixedLrc ? { id: fixedLrc, synced: true } : await lrclib(title, artist, seconds);
  return {
    id: `${lang}-${slug(artist.split(/&|ft\.?|,/i)[0])}-${slug(title)}`,
    title,
    artist,
    lang,
    videoIds: ids,
    duration: seconds || null,
    lrclibId: lrc?.id ?? null,
    synced: lrc?.synced ?? false,
    _ytTitle: ytTitle,
  };
}

async function pool(items, limit, fn) {
  const out = new Array(items.length);
  let next = 0;
  let done = 0;
  await Promise.all(
    Array.from({ length: limit }, async () => {
      while (next < items.length) {
        const i = next++;
        out[i] = await fn(items[i]);
        done++;
        const r = out[i];
        console.log(`[${done}/${items.length}] ${r ? "ok " : "-- "} ${items[i][0][0]} — ${items[i][0][1]}${r ? `  (${r.videoIds.length} vid, lrc ${r.lrclibId ?? "none"})` : ""}`);
        if (done % 25 === 0) await checkpoint(out);
      }
    })
  );
  return out;
}

async function checkpoint(out) {
  const partial = out.filter(Boolean).map(({ _ytTitle: _drop, ...rest }) => (void _drop, rest));
  await writeFile(OUT + ".partial", JSON.stringify(partial));
}

const primaryOf = (a) => a.split(/\s*(?:&|,|\bft\.?|\bfeat\.?)\s*/i)[0].trim();
const songKey = (title, artist) => `${norm(title).replace(/\s+/g, "")}|${norm(primaryOf(artist)).replace(/\s+/g, "")}`;

const jobs = [
  ...NEPALI.map((s) => [s, "ne"]),
  ...HINDI.map((s) => [s, "hi"]),
  ...ENGLISH.map((s) => [s, "en"]),
  ...WORLD.map(([title, artist, lang, ...ids]) => [[title, artist, ...ids], lang]),
];
// Playlist songs not already in the seed lists (all English-language here).
{
  const have = new Set(jobs.map(([s]) => songKey(s[0], s[1])));
  for (const pl of PLAYLISTS)
    for (const [title, artist] of pl.tracks) {
      const k = songKey(title, artist);
      if (have.has(k)) continue;
      have.add(k);
      jobs.push([[title, artist], "en"]);
    }
}

// Reuse prior results so re-runs only resolve new songs.
let previous = new Map();
try {
  let prev = JSON.parse(await readFile(OUT, "utf8"));
  if (!prev.length) prev = JSON.parse(await readFile(OUT + ".partial", "utf8").catch(() => "[]"));
  previous = new Map(prev.map((t) => [`${t.lang}|${t.title}|${t.artist}`, t]));
} catch {}

const results = await pool(jobs, 8, async ([song, lang]) => {
  const key = `${lang}|${song[0]}|${song[1]}`;
  if (previous.has(key) && !process.argv.includes("--fresh")) return previous.get(key);
  try {
    return await resolve(song, lang);
  } catch (e) {
    process.stderr.write(`! ${song[0]}: ${e.message}\n`);
    return null;
  }
});

const seen = new Set();
const kept = new Set([...previous.values()].map((t) => t.id));
const catalog = [];
const missing = [];
results.forEach((r, i) => {
  if (!r) return missing.push(jobs[i][0].slice(0, 2).join(" — "));
  // Two songs may share a video only if both were already in the catalog.
  if (seen.has(r.id) || (seen.has(r.videoIds[0]) && !kept.has(r.id))) return;
  seen.add(r.id);
  seen.add(r.videoIds[0]);
  catalog.push(r);
});

if (REPORT) {
  await writeFile(REPORT, JSON.stringify({ missing, catalog }, null, 2));
}
const clean = catalog.map(({ _ytTitle: _drop, ...rest }) => (void _drop, rest));
await writeFile(OUT, JSON.stringify(clean, null, 0).replace(/\},\{/g, "},\n{") + "\n");

// Playlists → catalog ids (by title + main artist).
{
  const byKey = new Map(clean.map((t) => [songKey(t.title, t.artist), t.id]));
  const lists = PLAYLISTS.map((pl) => {
    const ids = pl.tracks.map(([t, a]) => byKey.get(songKey(t, a))).filter(Boolean);
    const missing = pl.tracks.filter(([t, a]) => !byKey.get(songKey(t, a))).map(([t]) => t);
    if (missing.length) console.log(`playlist ${pl.name}: unresolved ${missing.join("; ")}`);
    return { id: pl.id, name: pl.name, owner: pl.owner, source: "spotify", trackIds: [...new Set(ids)] };
  });
  await writeFile(path.join(ROOT, "app/data/playlists.json"), JSON.stringify(lists, null, 2) + "\n");
}

const by = (l) => clean.filter((t) => t.lang === l);
console.log(
  `catalog: ${clean.length} tracks · ne ${by("ne").length} · hi ${by("hi").length} · en ${by("en").length}`
);
console.log(`lyrics: ${clean.filter((t) => t.lrclibId).length} (synced ${clean.filter((t) => t.synced).length})`);
if (missing.length) console.log(`unresolved: ${missing.join("; ")}`);

#!/usr/bin/env node
// Lyrics sync audit. Synced lyrics (LRC) are timed against one specific
// audio version. If the YouTube video we play is a different length, the
// karaoke drifts. For every track this script:
//   1. reads the real length of every candidate video (YouTube watch page)
//   2. reads the LRCLIB record's length
//   3. puts the video that matches the lyrics first (≤3s difference)
//   4. otherwise looks for another LRCLIB record that matches a video
//   5. otherwise stores a timing offset (video intro) and marks it "approx"
// Writes the results back into app/data/catalog.json.
//
//   node scripts/audit-lyrics.mjs [--report out.json]

import { readFile, writeFile } from "node:fs/promises";
import path from "node:path";
import { fileURLToPath } from "node:url";

const ROOT = path.resolve(path.dirname(fileURLToPath(import.meta.url)), "..");
const FILE = path.join(ROOT, "app/data/catalog.json");
const UA =
  "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124 Safari/537.36";
const TOL = 3; // seconds
const reportIdx = process.argv.indexOf("--report");

const norm = (s) =>
  (s ?? "")
    .toLowerCase()
    .normalize("NFD")
    .replace(/[\u0300-\u036f]/g, "")
    .replace(/[^\p{L}\p{N}]+/gu, "");

async function get(url, json = false) {
  for (let i = 0; i < 3; i++) {
    try {
      const r = await fetch(url, {
        headers: { "User-Agent": UA, "Accept-Language": "en-US,en;q=0.9" },
        signal: AbortSignal.timeout(12000),
      });
      if (r.status === 404) return null;
      if (!r.ok) throw new Error(String(r.status));
      return json ? await r.json() : await r.text();
    } catch {
      await new Promise((res) => setTimeout(res, 700 * (i + 1)));
    }
  }
  // A lyrics server that can't be reached is not a song without lyrics: leave that song as it is.
  if (json) throw new Error(`no answer from ${new URL(url).host}`);
  return null;
}

// Video lengths: search results list each video's length, and a search is
// rarely throttled, so look there first and fall back to the watch page.
function collectLengths(n, out) {
  if (!n || typeof n !== "object") return;
  if (Array.isArray(n)) return n.forEach((x) => collectLengths(x, out));
  const v = n.videoRenderer;
  if (v?.videoId && v.lengthText?.simpleText) {
    out.set(v.videoId, v.lengthText.simpleText.split(":").map(Number).reduce((a, b) => a * 60 + b, 0));
    return;
  }
  for (const k in n) collectLengths(n[k], out);
}
const searched = new Map();
async function searchLengths(q) {
  const html = await get(`https://www.youtube.com/results?search_query=${encodeURIComponent(q)}`);
  const m = html?.match(/var ytInitialData = (\{.*?\});<\/script>/s);
  if (m) {
    try {
      collectLengths(JSON.parse(m[1]), searched);
    } catch {}
  }
}
async function videoSeconds(id) {
  if (searched.has(id)) return searched.get(id);
  const html = await get(`https://www.youtube.com/watch?v=${id}`);
  const m = html?.match(/"lengthSeconds":"(\d+)"/);
  if (m) return +m[1];
  await searchLengths(id);
  return searched.get(id) ?? null;
}

const primary = (a) => a.split(/\s*(?:&|,|\bft\.?|\bfeat\.?)\s*/i)[0].trim();

async function lrclibCandidates(t) {
  const a = primary(t.artist);
  const urls = [
    `https://lrclib.net/api/search?track_name=${encodeURIComponent(t.title)}&artist_name=${encodeURIComponent(a)}`,
    `https://lrclib.net/api/search?q=${encodeURIComponent(`${a} ${t.title}`)}`,
  ];
  const tn = norm(t.title);
  const an = norm(a);
  const out = new Map();
  for (const u of urls) {
    const items = (await get(u, true)) ?? [];
    for (const it of items) {
      if (!it.syncedLyrics || it.instrumental) continue;
      const itn = norm(it.trackName);
      const ian = norm(it.artistName);
      if (!(itn.includes(tn) || tn.includes(itn))) continue;
      if (!(ian.includes(an) || an.includes(ian))) continue;
      out.set(it.id, { id: it.id, duration: it.duration, firstLine: firstTime(it.syncedLyrics) });
    }
  }
  return [...out.values()];
}

function firstTime(lrc) {
  const m = lrc?.match(/\[(\d+):(\d+(?:\.\d+)?)\]/);
  return m ? +m[1] * 60 + +m[2] : null;
}

async function audit(t) {
  if (t.videoIds.some((id) => !searched.has(id))) await searchLengths(`${t.title} ${primary(t.artist)}`);
  const vids = [];
  for (const id of t.videoIds) vids.push({ id, sec: await videoSeconds(id) });
  const known = vids.filter((v) => v.sec);
  const res = { id: t.id, title: t.title, artist: t.artist, before: t.lrclibId, status: "", note: "" };

  let rec = t.lrclibId ? await get(`https://lrclib.net/api/get/${t.lrclibId}`, true) : null;
  if (rec && !rec.syncedLyrics) rec = { ...rec, plainOnly: true };

  const pick = (videoId, lrc, offset, status, note) => {
    t.videoIds = [videoId, ...t.videoIds.filter((v) => v !== videoId)];
    const v = vids.find((x) => x.id === videoId);
    if (v?.sec) t.duration = v.sec;
    if (lrc != null) t.lrclibId = lrc;
    t.lyricOffset = Math.round(offset * 10) / 10;
    t.sync = status;
    t.synced = status === "exact" || status === "approx";
    Object.assign(res, { status, note, video: videoId, offset: t.lyricOffset });
  };

  // 1. Current lyrics match one of our videos?
  if (rec?.syncedLyrics && rec.duration && known.length) {
    const best = known.reduce((a, b) => (Math.abs(a.sec - rec.duration) <= Math.abs(b.sec - rec.duration) ? a : b));
    if (Math.abs(best.sec - rec.duration) <= TOL) {
      pick(best.id, null, 0, "exact", best.id === t.videoIds[0] ? "already matched" : "switched to matching video");
      return res;
    }
  }

  // 2. Another synced LRCLIB record that matches one of our videos?
  if (known.length) {
    const cands = await lrclibCandidates(t);
    let best = null;
    for (const c of cands)
      for (const v of known) {
        const d = Math.abs(v.sec - (c.duration ?? 0));
        // Prefer the primary video, then the smallest difference.
        const score = d + (v.id === t.videoIds[0] ? 0 : 0.5);
        if (d <= TOL && (!best || score < best.score)) best = { c, v, score };
      }
    if (best) {
      pick(best.v.id, best.c.id, 0, "exact", best.c.id === t.lrclibId ? "switched video" : "switched lyrics record");
      return res;
    }
  }

  // 3. Synced lyrics but no exact match: assume the video adds an intro.
  if (rec?.syncedLyrics) {
    const v = known.find((x) => x.id === t.videoIds[0]) ?? known[0];
    const diff = v && rec.duration ? v.sec - rec.duration : 0;
    const offset = diff > TOL && diff <= 75 ? diff : 0;
    pick(v?.id ?? t.videoIds[0], null, offset, "approx", `video ${v?.sec ?? "?"}s vs lyrics ${rec.duration ?? "?"}s`);
    return res;
  }

  // 4. Plain lyrics only (scroll with progress, no karaoke).
  if (rec?.plainLyrics) {
    pick(t.videoIds[0], null, 0, "plain", "only unsynced lyrics exist");
    return res;
  }
  pick(t.videoIds[0], null, 0, "none", "no lyrics on LRCLIB");
  t.lrclibId = t.lrclibId ?? null;
  return res;
}

const catalog = JSON.parse(await readFile(FILE, "utf8"));
const results = new Array(catalog.length);
let next = 0;
let done = 0;
await Promise.all(
  Array.from({ length: 4 }, async () => {
    while (next < catalog.length) {
      const i = next++;
      const redoApprox = process.argv.includes("--approx") && catalog[i].sync === "approx";
      // Timed against the captions of this exact video: better than any guess here.
      if (catalog[i].checked) {
        results[i] = { id: catalog[i].id, status: catalog[i].sync, note: "kept" };
        done++;
        continue;
      }
      if (process.argv.includes("--only-new") && catalog[i].sync && !redoApprox) {
        results[i] = { id: catalog[i].id, status: catalog[i].sync, note: "kept" };
        done++;
        continue;
      }
      try {
        results[i] = await audit(catalog[i]);
      } catch (e) {
        results[i] = { id: catalog[i].id, status: "error", note: e.message };
      }
      done++;
      if (done % 25 === 0) console.log(`  ${done}/${catalog.length}`);
    }
  })
);

await writeFile(FILE, JSON.stringify(catalog, null, 0).replace(/\},\{/g, "},\n{") + "\n");
const count = (s) => results.filter((r) => r.status === s).length;
console.log(
  `exact ${count("exact")} · approx ${count("approx")} · plain ${count("plain")} · none ${count("none")} · error ${count("error")}`
);
console.log(`switched video/lyrics: ${results.filter((r) => /switched/.test(r.note)).length}`);
if (reportIdx > 0) await writeFile(process.argv[reportIdx + 1], JSON.stringify(results, null, 2));

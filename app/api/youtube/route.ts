// YouTube, for the browser. Only YouTube's own hosts below are ever fetched, and
// the key stays on the server.
//   ?q=words   search videos: with YOUTUBE_API_KEY if there is one, else the way
//              YouTube's own website searches (unofficial, needs no key)
//   ?id=video  details of one video
//   &bulk      part of a playlist import: spares the key's small daily limit

import type { Video } from "../../lib/match";

const KEY = process.env.YOUTUBE_API_KEY;
const DAY = 864e5;
const cache = new Map<string, { at: number; videos: Video[] }>();
/** Searches under way: two people asking for the same song share one. */
const asking = new Map<string, Promise<Video[]>>();

// The hosting network keeps good answers for everyone, so a song that anyone looked
// for this week costs YouTube nothing. "Nothing found" is asked again sooner.
const answer = (videos: Video[]) =>
  Response.json({ videos }, { headers: { "Cache-Control": `public, max-age=3600, s-maxage=${videos.length ? 604800 : 3600}` } });

// Enough for one person importing a playlist, not for a script draining the server.
const LIMIT = 240;
const seen = new Map<string, number[]>();
function tooMany(ip: string) {
  const now = Date.now();
  if (seen.size > 5000) seen.clear();
  const times = (seen.get(ip) ?? []).filter((t) => now - t < 60_000);
  seen.set(ip, [...times, now]);
  return times.length >= LIMIT;
}

const seconds = (iso = "") => {
  const m = iso.match(/^P(?:(\d+)D)?T?(?:(\d+)H)?(?:(\d+)M)?(?:(\d+)S)?$/);
  return m ? +(m[1] ?? 0) * 86400 + +(m[2] ?? 0) * 3600 + +(m[3] ?? 0) * 60 + +(m[4] ?? 0) : null;
};
const text = (s: string) =>
  s.replace(/&(amp|quot|#39|lt|gt);/g, (_, e: string) => ({ amp: "&", quot: '"', "#39": "'", lt: "<", gt: ">" })[e] ?? "");

async function api<T>(path: string, params: Record<string, string>): Promise<T> {
  const res = await fetch(`https://www.googleapis.com/youtube/v3/${path}?${new URLSearchParams({ ...params, key: KEY! })}`, {
    signal: AbortSignal.timeout(8000),
  });
  if (!res.ok) throw new Error(`YouTube ${res.status}`);
  return res.json() as Promise<T>;
}

/** "1:02:03" → 3723 */
const clock = (s?: string) => (s && /^[\d:]+$/.test(s) ? s.split(":").reduce((n, x) => n * 60 + +x, 0) : null);

type Runs = { runs?: { text: string }[] };
type Renderer = { videoId: string; title?: Runs; ownerText?: Runs; lengthText?: { simpleText?: string } };
function* renderers(o: unknown): Generator<Renderer> {
  if (!o || typeof o !== "object") return;
  if ("videoRenderer" in o) yield o.videoRenderer as Renderer;
  else for (const v of Object.values(o)) yield* renderers(v);
}

// Too many searches at once make YouTube block the server for a while. So they go
// out one after another with a gap, and a "no" is respected: none for ten minutes.
const GAP = 400;
const REST = 10 * 60_000;
let nextTurn = 0;
let restUntil = 0;
class Busy extends Error {}

async function searchOpen(q: string): Promise<Video[]> {
  if (Date.now() < restUntil) throw new Busy();
  const turn = Math.max(Date.now(), nextTurn);
  if (turn - Date.now() > 15_000) throw new Busy(); // a long line: come back later
  nextTurn = turn + GAP;
  await new Promise((r) => setTimeout(r, turn - Date.now()));
  if (Date.now() < restUntil) throw new Busy();
  const res = await fetch("https://www.youtube.com/youtubei/v1/search?prettyPrint=false", {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({
      context: { client: { clientName: "WEB", clientVersion: "2.20261201.00.00", hl: "en" } },
      query: q,
      params: "EgIQAQ==", // videos only
    }),
    signal: AbortSignal.timeout(8000),
  });
  if (res.status === 403 || res.status === 429) {
    restUntil = Date.now() + REST;
    throw new Busy();
  }
  if (!res.ok) throw new Error(`YouTube ${res.status}`);
  const line = (r?: Runs) => (r?.runs ?? []).map((x) => x.text).join("");
  return [...renderers(await res.json())]
    .filter((v) => /^[\w-]{11}$/.test(v.videoId) && v.lengthText) // no length: a live stream
    .slice(0, 20)
    .map((v) => ({ id: v.videoId, title: line(v.title), channel: line(v.ownerText), duration: clock(v.lengthText?.simpleText) }));
}

/** The first way that works. */
async function search(q: string, bulk: boolean) {
  const ways = KEY ? (bulk ? [searchOpen, searchKey] : [searchKey, searchOpen]) : [searchOpen];
  let last: unknown;
  for (const way of ways)
    try {
      return await way(q);
    } catch (e) {
      last = e;
    }
  throw last;
}

async function searchKey(q: string): Promise<Video[]> {
  type Found = { items: { id: { videoId: string }; snippet: { title: string; channelTitle: string } }[] };
  type Details = { items: { id: string; contentDetails: { duration: string } }[] };
  const { items } = await api<Found>("search", {
    part: "snippet",
    type: "video",
    videoCategoryId: "10",
    videoEmbeddable: "true",
    maxResults: "15",
    q,
  });
  if (!items.length) return [];
  const more = await api<Details>("videos", { part: "contentDetails", id: items.map((v) => v.id.videoId).join(",") });
  const length = new Map(more.items.map((v) => [v.id, seconds(v.contentDetails.duration)]));
  return items.map((v) => ({
    id: v.id.videoId,
    title: text(v.snippet.title),
    channel: text(v.snippet.channelTitle),
    duration: length.get(v.id.videoId) ?? null,
  }));
}

async function one(id: string): Promise<Video[]> {
  const url = `https://www.youtube.com/oembed?format=json&url=${encodeURIComponent(`https://www.youtube.com/watch?v=${id}`)}`;
  const res = await fetch(url, { signal: AbortSignal.timeout(8000) });
  if (!res.ok) return []; // private, removed, or not allowed on other sites
  const d = (await res.json()) as { title: string; author_name: string };
  return [{ id, title: d.title, channel: d.author_name, duration: null }];
}

const fail = (error: string, status: number, wait?: number) =>
  Response.json({ error, videos: [], ...(wait ? { wait } : {}) }, { status, headers: { "Cache-Control": "no-store", ...(wait ? { "Retry-After": `${wait}` } : {}) } });

export async function GET(request: Request) {
  const p = new URL(request.url).searchParams;

  const id = p.get("id");
  const q = (p.get("q") ?? "").trim().replace(/\s+/g, " ").toLowerCase().slice(0, 100);
  if (id ? !/^[\w-]{11}$/.test(id) : q.length < 2) return fail("bad-request", 400);

  const at = id ? `id:${id}` : `q:${q}`;
  const hit = cache.get(at);
  if (hit && Date.now() - hit.at < DAY) return answer(hit.videos);
  if (tooMany(request.headers.get("x-forwarded-for")?.split(",")[0].trim() ?? "local")) return fail("slow-down", 429);

  try {
    let job = asking.get(at);
    if (!job) {
      job = id ? one(id) : search(q, p.has("bulk"));
      asking.set(at, job);
      const done = () => asking.delete(at);
      job.then(done, done);
    }
    const videos = await job;
    if (cache.size > 2000) cache.clear();
    cache.set(at, { at: Date.now(), videos });
    return answer(videos);
  } catch (e) {
    return e instanceof Busy ? fail("busy", 503, Math.max(20, Math.ceil((restUntil - Date.now()) / 1000))) : fail("unreachable", 502);
  }
}

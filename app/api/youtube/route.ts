// YouTube, through its official API. Only the YouTube hosts below are ever
// fetched, and the key stays on the server.
//   ?status    is search set up?
//   ?q=words   search music videos (needs YOUTUBE_API_KEY)
//   ?id=video  details of one video (works without a key)

export type Video = { id: string; title: string; channel: string; duration: number | null };

const KEY = process.env.YOUTUBE_API_KEY;
const DAY = 864e5;
const cache = new Map<string, { at: number; videos: Video[] }>();

// A search costs 100 of a day's 10,000 free units, so visitors get a fair share each.
const LIMIT = 20;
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
  if (!res.ok) throw new Error(res.status === 403 ? "quota" : `YouTube ${res.status}`);
  return res.json() as Promise<T>;
}

async function search(q: string): Promise<Video[]> {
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

const fail = (error: string, status: number) => Response.json({ error, videos: [] }, { status });

export async function GET(request: Request) {
  const p = new URL(request.url).searchParams;
  if (p.has("status")) return Response.json({ search: !!KEY });

  const id = p.get("id");
  const q = (p.get("q") ?? "").trim().toLowerCase().slice(0, 100);
  if (id ? !/^[\w-]{11}$/.test(id) : q.length < 2) return fail("bad-request", 400);

  const at = id ? `id:${id}` : `q:${q}`;
  const hit = cache.get(at);
  if (hit && Date.now() - hit.at < DAY) return Response.json({ videos: hit.videos });
  if (!id && !KEY) return fail("not-configured", 503);
  if (tooMany(request.headers.get("x-forwarded-for")?.split(",")[0].trim() ?? "local")) return fail("slow-down", 429);

  try {
    const videos = id ? await one(id) : await search(q);
    if (cache.size > 2000) cache.clear();
    cache.set(at, { at: Date.now(), videos });
    return Response.json({ videos });
  } catch (e) {
    return fail(e instanceof Error && e.message === "quota" ? "quota" : "unreachable", 502);
  }
}

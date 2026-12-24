// Song names of a public Spotify playlist, album or song, from the page Spotify
// makes for embedding on other sites. Unofficial, and needs no key. Spotify lists
// at most 100 songs there. No audio is read.
//   ?url=https://open.spotify.com/playlist/…

import { caller, limiter } from "../../lib/limit";
import { spotifyLink, type Named } from "../../lib/match";

export type SpotifyAnswer = { name: string; songs: Named[]; more: boolean; url: string };

type Entity = {
  name?: string;
  duration?: number;
  artists?: { name: string }[];
  trackList?: { title?: string; subtitle?: string; duration?: number }[];
};

const MAX = 100;
const FRESH = 60_000;
const tooMany = limiter(30);
const cache = new Map<string, { at: number; answer: SpotifyAnswer }>();

const fail = (error: string, status: number) => Response.json({ error }, { status });
const seconds = (ms?: number) => (ms ? Math.round(ms / 1000) : undefined);
const clean = (s = "") => s.replace(/\u00a0/g, " ").trim();

export async function GET(request: Request) {
  const link = spotifyLink(new URL(request.url).searchParams.get("url") ?? "");
  if (!link) return fail("bad-link", 400);
  const hit = cache.get(link.url);
  if (hit && Date.now() - hit.at < FRESH) return Response.json(hit.answer);
  if (tooMany(caller(request))) return fail("slow-down", 429);

  let entity: Entity | undefined;
  try {
    // The address is built from a checked type and ID, never from the pasted text.
    const res = await fetch(`https://open.spotify.com/embed/${link.kind}/${link.id}`, {
      headers: { "User-Agent": "Mozilla/5.0" },
      signal: AbortSignal.timeout(10_000),
    });
    if (res.status === 404) return fail("not-found", 404);
    if (!res.ok) return fail("unreachable", 502);
    const data = (await res.text()).match(/<script id="__NEXT_DATA__"[^>]*>([\s\S]*?)<\/script>/)?.[1];
    if (!data) return fail("unreachable", 502);
    const props = (JSON.parse(data) as { props?: { pageProps?: { status?: number; state?: { data?: { entity?: Entity } } } } }).props?.pageProps;
    entity = props?.state?.data?.entity;
  } catch {
    return fail("unreachable", 502);
  }
  if (!entity?.name) return fail("not-found", 404);

  const songs: Named[] =
    link.kind === "track"
      ? [{ title: clean(entity.name), artist: (entity.artists ?? []).map((a) => a.name).join(", "), seconds: seconds(entity.duration) }]
      : (entity.trackList ?? []).filter((t) => t.title).map((t) => ({ title: clean(t.title), artist: clean(t.subtitle), seconds: seconds(t.duration) }));
  if (!songs.length) return fail("empty", 404);

  const answer: SpotifyAnswer = { name: clean(entity.name), songs, more: songs.length >= MAX, url: link.url };
  if (cache.size > 500) cache.clear();
  cache.set(link.url, { at: Date.now(), answer });
  return Response.json(answer);
}

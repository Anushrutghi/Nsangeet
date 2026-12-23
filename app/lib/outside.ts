// Music from outside the catalog: YouTube videos and Spotify playlists.

import { TRACK_BY_ID, type Track } from "./catalog";
import { pickVideos, tidyTitle, type Named, type Video } from "./match";
import { registerTracks } from "./userdata";

// ---------- YouTube ----------

export type Problem = "slow-down" | "busy" | "unreachable";
export type Found = { tracks: Track[]; error?: Problem };

export const fromYouTube = (t: Track) => t.id.startsWith("yt-");

const toTrack = (v: Video): Track => ({
  id: `yt-${v.id}`,
  ...tidyTitle(v.title, v.channel),
  lang: "en",
  videoIds: [v.id],
  duration: v.duration,
  lrclibId: null,
  synced: false,
  sync: "none",
});
const known = (t: Track) => {
  registerTracks([t]);
  return TRACK_BY_ID.get(t.id) ?? t;
};

type Answer = { videos: Video[]; error?: Problem; /** Seconds until asking again makes sense. */ wait?: number };
/** What was asked before, so going back to a search is instant. */
const asked = new Map<string, Answer>();

async function ask(params: Record<string, string>, signal?: AbortSignal): Promise<Answer> {
  // Written the same way every time, so the same search is answered from a cache.
  if (params.q) params = { ...params, q: params.q.trim().replace(/\s+/g, " ").toLowerCase().slice(0, 100) };
  const key = params.chart ? `chart:${params.chart}` : params.id ? `id:${params.id}` : `q:${params.q}`;
  const before = asked.get(key);
  if (before) return before;
  try {
    const res = await fetch(`/api/youtube?${new URLSearchParams(params)}`, { signal });
    const got = (await res.json()) as Answer;
    if (!got.error) {
      if (asked.size > 300) asked.clear();
      asked.set(key, got);
    }
    return got;
  } catch (e) {
    if (signal?.aborted) throw e;
    return { videos: [], error: "unreachable" };
  }
}
const list = async (params: Record<string, string>, signal?: AbortSignal): Promise<Found> => {
  const { videos, error } = await ask(params, signal);
  return { tracks: videos.map((v) => known(toTrack(v))), error };
};
export const searchYouTube = (q: string, signal?: AbortSignal) => list({ q }, signal);
export const youtubeChart = (chart: "india" | "world") => list({ chart });
export const lookUpVideo = (id: string, signal?: AbortSignal) => list({ id }, signal);

export class SearchError extends Error {
  constructor(
    public problem: Problem,
    public wait = 180,
  ) {
    super(problem);
  }
}

/** This exact song on YouTube, under its own name, with two more uploads as backup. Null if there is none. */
export async function findOnYouTube(want: Named): Promise<Track | null> {
  const { videos, error, wait } = await ask({ q: `${want.artist} ${want.title}`, bulk: "" });
  if (error) throw new SearchError(error, wait);
  const best = pickVideos(want, videos).slice(0, 3);
  if (!best.length) return null;
  return known({
    ...toTrack(best[0]),
    title: want.title,
    artist: want.artist || best[0].channel,
    videoIds: best.map((v) => v.id),
    sync: "approx", // the name is clean, so lyrics can be looked up
  });
}

// ---------- Spotify (official API; sign-in with PKCE, so there is no secret) ----------
// Spotify only shares the songs of playlists that the signed-in person owns.

const CLIENT = process.env.NEXT_PUBLIC_SPOTIFY_CLIENT_ID;
const TOKEN = "wubz-spotify-token";
const LOGIN = "wubz-spotify-login";
export const spotifyReady = !!CLIENT;

const back = () => `${location.origin}/import/spotify`;
const b64 = (b: ArrayBuffer | Uint8Array) =>
  btoa(String.fromCharCode(...new Uint8Array(b)))
    .replace(/\+/g, "-")
    .replace(/\//g, "_")
    .replace(/=+$/, "");

export async function spotifyLogin() {
  const verifier = b64(crypto.getRandomValues(new Uint8Array(48)));
  const state = b64(crypto.getRandomValues(new Uint8Array(16)));
  sessionStorage.setItem(LOGIN, JSON.stringify({ verifier, state }));
  location.href = `https://accounts.spotify.com/authorize?${new URLSearchParams({
    client_id: CLIENT!,
    response_type: "code",
    redirect_uri: back(),
    scope: "playlist-read-private playlist-read-collaborative",
    code_challenge_method: "S256",
    code_challenge: b64(await crypto.subtle.digest("SHA-256", new TextEncoder().encode(verifier))),
    state,
  })}`;
}

/** Finishes a sign-in when Spotify sends the browser back. True if signed in. */
export async function spotifySession(): Promise<boolean> {
  const p = new URLSearchParams(location.search);
  if (p.has("code") || p.has("error")) {
    const login = JSON.parse(sessionStorage.getItem(LOGIN) ?? "null") as { verifier: string; state: string } | null;
    sessionStorage.removeItem(LOGIN);
    history.replaceState(null, "", "/import/spotify");
    if (p.has("code") && login && p.get("state") === login.state) {
      const res = await fetch("https://accounts.spotify.com/api/token", {
        method: "POST",
        body: new URLSearchParams({
          grant_type: "authorization_code",
          code: p.get("code")!,
          redirect_uri: back(),
          client_id: CLIENT!,
          code_verifier: login.verifier,
        }),
      });
      if (!res.ok) throw new Error("Spotify didn’t accept the sign-in. Try again.");
      const t = (await res.json()) as { access_token: string; expires_in: number };
      sessionStorage.setItem(TOKEN, JSON.stringify({ token: t.access_token, until: Date.now() + (t.expires_in - 60) * 1000 }));
    }
  }
  return !!token();
}

function token() {
  const t = JSON.parse(sessionStorage.getItem(TOKEN) ?? "null") as { token: string; until: number } | null;
  return t && t.until > Date.now() ? t.token : null;
}
export const spotifyLogout = () => sessionStorage.removeItem(TOKEN);

async function spotify<T>(path: string): Promise<T> {
  const res = await fetch(`https://api.spotify.com/v1/${path}`, { headers: { Authorization: `Bearer ${token()}` } });
  if (res.status === 401) spotifyLogout();
  if (!res.ok)
    throw new Error(
      res.status === 401
        ? "Your Spotify sign-in ended. Connect again."
        : res.status === 429
          ? "Spotify asks us to slow down. Try again in a minute."
          : res.status === 403 || res.status === 404
            ? "Spotify only shares playlists that you own. Paste the songs as a list instead."
            : "Spotify didn’t answer. Try again.",
    );
  return res.json() as Promise<T>;
}

export type SpotifyList = { id: string; name: string; image: string | null; total: number };
type ApiList = { id: string; name: string; images?: { url: string }[] | null; items?: { total: number }; tracks?: { total: number } };
const toList = (p: ApiList): SpotifyList => ({ id: p.id, name: p.name, image: p.images?.[0]?.url ?? null, total: (p.items ?? p.tracks)?.total ?? 0 });

export async function spotifyLists(): Promise<SpotifyList[]> {
  const me = await spotify<{ id: string }>("me");
  const all: (ApiList & { owner?: { id: string } })[] = [];
  for (let offset = 0; offset < 500; offset += 50) {
    const page = await spotify<{ items: (ApiList & { owner?: { id: string } })[]; next: string | null }>(`me/playlists?limit=50&offset=${offset}`);
    all.push(...page.items.filter(Boolean));
    if (!page.next) break;
  }
  return all.filter((p) => p.owner?.id === me.id).map(toList);
}
export const spotifyList = async (id: string) => toList(await spotify<ApiList>(`playlists/${id}`));

export async function spotifySongs(id: string): Promise<Named[]> {
  type Song = { name?: string; artists?: { name: string }[] } | null;
  const out: Named[] = [];
  for (let offset = 0; offset < 2000; offset += 50) {
    const page = await spotify<{ items: { item?: Song; track?: Song }[]; next: string | null }>(`playlists/${id}/items?limit=50&offset=${offset}`);
    for (const x of page.items) {
      const t = x.item ?? x.track;
      if (t?.name) out.push({ title: t.name, artist: (t.artists ?? []).map((a) => a.name).join(", ") });
    }
    if (!page.next) break;
  }
  return out;
}

import { NextRequest, NextResponse } from "next/server";
import type { FreeTrack } from "../../lib/freeplayer";

export const dynamic = "force-dynamic";

const PAGE = 50;
const TAGS = new Set(["lofi", "hiphop", "pop", "electronic", "rock", "jazz", "ambient", "acoustic"]);

type JamendoTrack = {
  id: string;
  name: string;
  duration: number;
  artist_name: string;
  image: string;
  audio: string;
  shareurl: string;
  license_ccurl: string;
};

/** Names arrive HTML-escaped. */
const decode = (s: string) =>
  s
    .replace(/&quot;/g, '"')
    .replace(/&#0?39;/g, "'")
    .replace(/&lt;/g, "<")
    .replace(/&gt;/g, ">")
    .replace(/&amp;/g, "&");

/** GET /api/songs?q=…|tag=…&offset=… → { tracks, more } */
export async function GET(req: NextRequest) {
  const clientId = process.env.JAMENDO_CLIENT_ID;
  if (!clientId) {
    return NextResponse.json({ error: "Songs aren’t set up on this server yet." }, { status: 503 });
  }
  const sp = req.nextUrl.searchParams;
  const q = (sp.get("q") ?? "").trim().slice(0, 80);
  const tag = sp.get("tag") ?? "";
  const offset = Math.min(1000, Math.max(0, Math.floor(Number(sp.get("offset")) || 0)));

  const url = new URL("https://api.jamendo.com/v3.0/tracks/");
  url.search = new URLSearchParams({
    client_id: clientId,
    format: "json",
    limit: String(PAGE),
    offset: String(offset),
    audioformat: "mp32",
  }).toString();
  if (q) url.searchParams.set("search", q);
  else {
    if (TAGS.has(tag)) url.searchParams.set("fuzzytags", tag);
    url.searchParams.set("order", "popularity_month");
  }

  try {
    // A short shared cache keeps us inside Jamendo's monthly request limit.
    const res = await fetch(url, { next: { revalidate: 600 }, signal: AbortSignal.timeout(10000) });
    const data = (await res.json()) as {
      headers?: { status?: string; error_message?: string };
      results?: JamendoTrack[];
    };
    if (!res.ok || data.headers?.status !== "success") {
      console.error("jamendo:", res.status, data.headers?.error_message);
      return NextResponse.json({ error: "Songs aren’t loading right now." }, { status: 502 });
    }
    const rows = data.results ?? [];
    const tracks: FreeTrack[] = rows
      .filter((t) => t.audio)
      .map((t) => ({
        id: `jam-${t.id}`,
        title: decode(t.name),
        artist: decode(t.artist_name),
        image: t.image,
        audio: t.audio,
        duration: t.duration,
        link: t.shareurl,
        license: t.license_ccurl,
      }));
    return NextResponse.json({ tracks, more: rows.length === PAGE });
  } catch (e) {
    console.error("jamendo:", e instanceof Error ? e.name : "request failed");
    return NextResponse.json({ error: "Songs aren’t loading right now." }, { status: 502 });
  }
}

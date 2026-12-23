// Matching song names from elsewhere (Spotify, a pasted list, a CSV) to catalog
// tracks. Pure functions, tested in tests/match.test.ts.

export type Named = { title: string; artist: string; seconds?: number };
type Song = Named & { id: string };

const fold = (s: string) =>
  s
    .toLowerCase()
    .normalize("NFKD")
    .replace(/[\u0300-\u036f]/g, "");

/** "Closer (feat. Halsey) - Radio Edit" → "closer" */
export function titleKey(s: string) {
  return fold(s)
    .replace(/[([](?:feat|ft|with|from|official|lyric|audio|video|remaster|\d{4})[^)\]]*[)\]]/g, "")
    .replace(/\s-\s.*(?:remaster|version|edit|mix|live|from|feat|soundtrack).*$/, "")
    .replace(/\b(?:feat|ft)\.?\s.*$/, "")
    .replace(/[^\p{L}\p{M}\p{N}]+/gu, "");
}

const squash = (s: string) => fold(s).replace(/[^\p{L}\p{M}\p{N}]+/gu, "");

const names = (s: string) =>
  fold(s)
    .split(/\s*(?:&|,|;|\/|\band\b|\bx\b|\bft\.?|\bfeat\.?)\s*/)
    .map((x) => x.replace(/[^\p{L}\p{M}\p{N}]+/gu, ""))
    .filter((x) => x.length > 1);

const sameArtist = (a: string, b: string) => {
  const y = names(b);
  return names(a).some((x) => y.some((z) => x === z || (Math.min(x.length, z.length) > 3 && (x.includes(z) || z.includes(x)))));
};

// A remix, live take or cover is a different song from the original.
const VERSIONS =
  /\b(?:remix|live|acoustic|slowed|reverb|sped up|speed up|nightcore|8d|kar[ao]+ke|sequel|instrumental|cover|covered|mashup|lofi|lo-fi|reaction|tutorial|loop|hours?|unplugged|demo|reprise)\b/g;
const versions = (s: string) => new Set(fold(s).match(VERSIONS));
const sameVersion = (want: string, got: string) => {
  const a = versions(want);
  const b = versions(got);
  return a.size === b.size && [...a].every((v) => b.has(v));
};

function distance(a: string, b: string) {
  let row = Array.from({ length: b.length + 1 }, (_, i) => i);
  for (let i = 1; i <= a.length; i++) {
    const next = [i];
    for (let j = 1; j <= b.length; j++) next[j] = Math.min(row[j] + 1, next[j - 1] + 1, row[j - 1] + +(a[i - 1] !== b[j - 1]));
    row = next;
  }
  return row[b.length];
}
const wordsOf = (s: string) => fold(s).match(/[\p{L}\p{M}\p{N}]+/gu) ?? [];

/** Nepali and Hindi names have many spellings: "Lekaki He Maya", "Lekaki Hey Maya". */
function spelledAlike(title: string, video: string) {
  const want = wordsOf(title.replace(/[([].*/, ""));
  const got = wordsOf(video);
  return want.length > 1 && want.every((w) => got.some((g) => distance(w, g) <= Math.max(1, Math.floor(Math.max(w.length, g.length) / 3))));
}

export type Video = { id: string; title: string; channel: string; duration: number | null };

/**
 * The videos that are this song, best first. The title must be in the video's
 * name, the version must be the same, and the artist and the length must fit.
 */
export function pickVideos(want: Named, videos: Video[]): Video[] {
  const title = titleKey(want.title);
  const full = squash(want.title);
  const artists = names(want.artist);
  if (!title) return [];
  const scored: [number, Video][] = [];
  videos.forEach((v, i) => {
    const text = squash(v.title);
    const channel = squash(v.channel);
    if (!sameVersion(want.title, v.title)) return;
    // "Ko Hola Tyo 2" is not "Ko Hola Tyo".
    const after = text.split(title)[1] ?? "";
    if (/^[2-9](?!\d)/.test(after) && !/\d/.test(want.title)) return;
    const by = artists.some((a) => channel.includes(a) || text.replace(title, "").includes(a));
    const off = want.seconds && v.duration ? Math.abs(v.duration - want.seconds) : null;
    const exact = text.includes(title) || text.includes(full);
    if (!exact && !(by && off != null && off <= 5 && spelledAlike(want.title, v.title))) return;
    // Film songs are often uploaded without the singer: then the length must be the same.
    if (artists.length && !by && (off == null || off > 4)) return;
    if (off != null && off > 60) return;
    let score = -i;
    if (by) score += 6;
    if (!exact) score -= 8;
    if (off != null) score += off <= 3 ? 10 : off <= 12 ? 6 : off <= 30 ? 1 : -4;
    if (/ - topic$/i.test(v.channel) || artists.some((a) => channel === a || channel === `${a}vevo`)) score += 4;
    if (/official/i.test(v.title)) score += 2;
    scored.push([score, v]);
  });
  return scored.sort((a, b) => b[0] - a[0]).map(([, v]) => v);
}

/** Builds a finder over a catalog. A match needs both the title and an artist to agree. */
export function matcher<T extends Song>(catalog: T[]) {
  const byTitle = new Map<string, T[]>();
  for (const t of catalog) {
    const k = titleKey(t.title);
    if (k) byTitle.set(k, [...(byTitle.get(k) ?? []), t]);
  }
  return (want: Named): T | null => (byTitle.get(titleKey(want.title)) ?? []).find((t) => sameArtist(t.artist, want.artist) && sameVersion(want.title, t.title)) ?? null;
}

function csvRows(text: string) {
  const rows: string[][] = [[""]];
  let quoted = false;
  for (let i = 0; i < text.length; i++) {
    const c = text[i];
    const row = rows[rows.length - 1];
    if (quoted) {
      if (c !== '"') row[row.length - 1] += c;
      else if (text[i + 1] === '"') row[row.length - 1] += text[i++];
      else quoted = false;
    } else if (c === '"') quoted = true;
    else if (c === ",") row.push("");
    else if (c === "\n") rows.push([""]);
    else if (c !== "\r") row[row.length - 1] += c;
  }
  return rows;
}

/** Reads "Artist - Title" lines, or a CSV with track and artist columns. */
export function parseList(text: string): Named[] {
  const clean = text.replace(/^\uFEFF/, "").trim();
  if (!clean) return [];
  const head = clean.split("\n")[0].toLowerCase();
  if (head.includes(",") && /track name|title|song/.test(head) && head.includes("artist")) {
    const [cols, ...rows] = csvRows(clean);
    const at = (re: RegExp) => cols.findIndex((c) => re.test(c.trim().toLowerCase()));
    const t = at(/^(track name|title|song|track|name|song name)$/);
    const a = at(/^artist/);
    if (t >= 0 && a >= 0)
      return rows.map((r) => ({ title: (r[t] ?? "").trim(), artist: (r[a] ?? "").trim() })).filter((x) => x.title);
  }
  return clean
    .split("\n")
    .map((l) => l.replace(/^\s*\d+[.)]\s+/, "").trim())
    .filter(Boolean)
    .map((l) => {
      const m = l.match(/^(.+?)\s+[-–—]\s+(.+)$/);
      return m ? { artist: m[1], title: m[2] } : { artist: "", title: l };
    });
}

const CLUTTER = /\s*[([][^)\]]*\b(official|lyrics?|audio|video|visuali[sz]er|4k|hd|mv)\b[^)\]]*[)\]]|\s+[-|]?\s*official (music )?(video|audio)\s*$/gi;

/** "The Weeknd - Starboy (Official Video)" → Starboy, The Weeknd. The Android app does the same. */
export function tidyTitle(title: string, channel: string): Named {
  const from = channel.replace(/ - Topic$/, "").trim();
  const clean = title.replace(CLUTTER, "").split(/ \|\|? /)[0].replace(/^[ |-]+|[ |-]+$/g, "") || title;
  const [artist, ...rest] = clean.split(" - ");
  return rest.length && from && artist.toLowerCase().includes(from.toLowerCase()) ? { title: rest.join(" - ").trim(), artist: artist.trim() } : { title: clean, artist: from };
}

/** The video in a YouTube link, or null. */
export function youtubeId(text: string): string | null {
  let u: URL;
  try {
    u = new URL(text.trim());
  } catch {
    return null;
  }
  const host = u.hostname.replace(/^(www|m|music)\./, "");
  const id =
    host === "youtu.be"
      ? u.pathname.slice(1)
      : host === "youtube.com"
        ? (u.searchParams.get("v") ?? u.pathname.match(/^\/(?:shorts|live|embed)\/([^/]+)/)?.[1])
        : null;
  return id && /^[\w-]{11}$/.test(id) ? id : null;
}

/** What a Spotify link points to, or null. */
export function spotifyLink(text: string): { kind: "playlist" | "album" | "track"; id: string; url: string } | null {
  const m = text
    .trim()
    .match(/^(?:(?:https?:\/\/)?open\.spotify\.com\/(?:intl-[a-z-]+\/)?(?:embed\/)?(?:user\/[^/?#]+\/)?|spotify:)(playlist|album|track)[/:]([A-Za-z0-9]{22})(?:[?#/].*)?$/);
  if (!m) return null;
  const kind = m[1] as "playlist" | "album" | "track";
  return { kind, id: m[2], url: `https://open.spotify.com/${kind}/${m[2]}` };
}

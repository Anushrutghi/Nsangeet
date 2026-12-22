// Matching song names from elsewhere (Spotify, a pasted list, a CSV) to catalog
// tracks. Pure functions, tested in tests/match.test.ts.

export type Named = { title: string; artist: string };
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

const names = (s: string) =>
  fold(s)
    .split(/\s*(?:&|,|;|\/|\band\b|\bx\b|\bft\.?|\bfeat\.?)\s*/)
    .map((x) => x.replace(/[^\p{L}\p{M}\p{N}]+/gu, ""))
    .filter((x) => x.length > 1);

const sameArtist = (a: string, b: string) => {
  const y = names(b);
  return names(a).some((x) => y.some((z) => x === z || (Math.min(x.length, z.length) > 3 && (x.includes(z) || z.includes(x)))));
};

/** Builds a finder over a catalog. A match needs both the title and an artist to agree. */
export function matcher<T extends Song>(catalog: T[]) {
  const byTitle = new Map<string, T[]>();
  for (const t of catalog) {
    const k = titleKey(t.title);
    if (k) byTitle.set(k, [...(byTitle.get(k) ?? []), t]);
  }
  return (want: Named): T | null => (byTitle.get(titleKey(want.title)) ?? []).find((t) => sameArtist(t.artist, want.artist)) ?? null;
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

/** The playlist in a Spotify link, or null. */
export function spotifyPlaylistId(text: string): string | null {
  return text.trim().match(/^(?:https:\/\/open\.spotify\.com\/(?:intl-[a-z-]+\/)?playlist\/|spotify:playlist:)([A-Za-z0-9]{22})(?:[?#/].*)?$/)?.[1] ?? null;
}

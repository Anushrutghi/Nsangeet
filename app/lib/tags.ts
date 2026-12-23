// The name of a song inside a music file.

/** "03 - Sabin Rai - Samarpan.mp3" → Samarpan, Sabin Rai */
export function fileName(name: string) {
  const clean = name
    .replace(/\.[a-z0-9]{2,4}$/i, "")
    .replace(/_/g, " ")
    .replace(/^\d{1,3}\s*[-.)]\s*/, "")
    .trim();
  const [artist, ...rest] = clean.split(" - ");
  return rest.length ? { title: rest.join(" - ").trim(), artist: artist.trim() } : { title: clean || name, artist: "" };
}

const ENCODINGS = ["windows-1252", "utf-16", "utf-16be", "utf-8"];

/** Title and artist from an MP3's ID3v2 tag. Empty when there are none. */
export function readId3(b: Uint8Array) {
  const out = { title: "", artist: "" };
  if (b.length < 20 || b[0] !== 0x49 || b[1] !== 0x44 || b[2] !== 0x33) return out;
  const version = b[3];
  if (version !== 3 && version !== 4) return out;
  const small = (i: number) => (b[i] << 21) | (b[i + 1] << 14) | (b[i + 2] << 7) | b[i + 3];
  const plain = (i: number) => ((b[i] << 24) | (b[i + 1] << 16) | (b[i + 2] << 8) | b[i + 3]) >>> 0;
  const end = Math.min(b.length, 10 + small(6));
  let i = 10;
  if (b[5] & 0x40) i += version === 4 ? small(10) : 4 + plain(10);
  while (i + 10 < end && b[i] !== 0) {
    const id = String.fromCharCode(b[i], b[i + 1], b[i + 2], b[i + 3]);
    const size = version === 4 ? small(i + 4) : plain(i + 4);
    const next = i + 10 + size;
    if (size < 1 || next > end) break;
    const key = id === "TIT2" ? "title" : id === "TPE1" ? "artist" : null;
    if (key && b[i + 10] < 4) out[key] = new TextDecoder(ENCODINGS[b[i + 10]]).decode(b.subarray(i + 11, next)).replace(/\0+$/, "").replace(/\0+/g, ", ").trim();
    i = next;
  }
  return out;
}

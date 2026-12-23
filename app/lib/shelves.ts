// Rows on Discover that change by themselves: new songs and charts from YouTube,
// and songs like the last one played.

import type { Track } from "./catalog";
import { searchYouTube, youtubeChart, type Found } from "./outside";
import { radio } from "./similar";

export type Shelf = { title: string; tracks: Track[] };

/** One song, not an hour of them or a short clip. */
const single = (t: Track) => !t.duration || (t.duration > 90 && t.duration < 600);

/** Hands over the rows as they come, always in the same order. What YouTube doesn't answer is left out until the next visit. */
export function loadShelves(last: Track | undefined, show: (shelves: Shelf[]) => void) {
  const year = new Date().getFullYear();
  // The same words for everyone, so the server asks YouTube only once in a while.
  const asks: [string, Promise<Found>][] = [
    ["New Nepali songs", searchYouTube(`new nepali songs ${year}`)],
    ["New Hindi songs", searchYouTube(`new bollywood songs ${year}`)],
    ["Top songs in India", youtubeChart("india")],
    ["Top songs in the world", youtubeChart("world")],
  ];
  const rows: Shelf[] = [{ title: `Because you played ${last?.title}`, tracks: last ? radio(last, 20) : [] }, ...asks.map(([title]) => ({ title, tracks: [] }))];
  const tell = () => show(rows.filter((r) => r.tracks.length > 0));
  tell();
  asks.forEach(async ([, ask], i) => {
    rows[i + 1].tracks = (await ask).tracks.filter(single);
    tell();
  });
}

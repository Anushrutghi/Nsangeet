import assert from "node:assert/strict";
import { test } from "node:test";
import { matcher, parseList, pickVideos, spotifyLink, tidyTitle, titleKey, youtubeId } from "../app/lib/match.ts";

const catalog = [
  { id: "1", title: "Closer", artist: "The Chainsmokers ft. Halsey" },
  { id: "2", title: "Hello", artist: "Adele" },
  { id: "3", title: "Señorita", artist: "Shawn Mendes & Camila Cabello" },
  { id: "4", title: "नेपाली", artist: "Sabin Rai" },
];
const find = matcher(catalog);

test("matches the same song written differently", () => {
  assert.equal(find({ title: "Closer (feat. Halsey)", artist: "The Chainsmokers" })?.id, "1");
  assert.equal(find({ title: "Hello - 2015 Remaster", artist: "adele" })?.id, "2");
  assert.equal(find({ title: "Senorita", artist: "Camila Cabello" })?.id, "3");
  assert.equal(find({ title: "नेपाली", artist: "Sabin Rai" })?.id, "4");
});
test("never matches another artist's song of the same name", () => {
  assert.equal(find({ title: "Hello", artist: "Lionel Richie" }), null);
  assert.equal(find({ title: "Hello", artist: "" }), null);
});
test("keeps vowel signs, so different Nepali words stay different", () => {
  assert.notEqual(titleKey("माया"), titleKey("मेयो"));
});
test("reads lines and CSV", () => {
  assert.deepEqual(parseList("1. Adele - Hello\n\nJust a title"), [
    { artist: "Adele", title: "Hello" },
    { artist: "", title: "Just a title" },
  ]);
  assert.deepEqual(parseList('Track URI,"Track Name","Artist Name(s)"\r\nx,"Hello, ""you""","A, B"'), [{ title: 'Hello, "you"', artist: "A, B" }]);
});
test("accepts only real links", () => {
  for (const u of ["https://youtu.be/YQHsXMglC9A?si=x", "https://music.youtube.com/watch?v=YQHsXMglC9A", "https://www.youtube.com/shorts/YQHsXMglC9A"])
    assert.equal(youtubeId(u), "YQHsXMglC9A");
  for (const u of ["https://evil.com/watch?v=YQHsXMglC9A", "https://youtube.com.evil.com/watch?v=YQHsXMglC9A", "hello", "https://youtu.be/x"])
    assert.equal(youtubeId(u), null);
  const id = "37i9dQZF1DXcBWIGoYBM5M";
  for (const u of [`https://open.spotify.com/playlist/${id}?si=1`, `open.spotify.com/intl-de/playlist/${id}`, `spotify:playlist:${id}`, `https://open.spotify.com/user/me/playlist/${id}`])
    assert.equal(spotifyLink(u)?.url, `https://open.spotify.com/playlist/${id}`);
  assert.equal(spotifyLink(`https://open.spotify.com/album/${id}`)?.kind, "album");
  for (const u of [`https://open.spotify.com.evil.com/playlist/${id}`, `https://evil.com/open.spotify.com/playlist/${id}`, "https://open.spotify.com/artist/" + id, "hello"])
    assert.equal(spotifyLink(u), null);
});
test("another version is another song", () => {
  assert.equal(find({ title: "Hello - Live", artist: "Adele" }), null);
  assert.equal(find({ title: "Hello (Remix)", artist: "Adele" }), null);
});
test("picks the right video", () => {
  const v = (id: string, title: string, channel: string, duration: number | null) => ({ id, title, channel, duration });
  const best = (want: Parameters<typeof pickVideos>[0], ...videos: ReturnType<typeof v>[]) => pickVideos(want, videos)[0]?.id;
  const nobody = { title: "Nobody", artist: "Mitski", seconds: 193 };
  assert.equal(
    best(nobody, v("slow", "Nobody - Mitski (slowed + reverb)", "Slowplay", 259), v("hour", "Mitski Nobody 1 hour", "x", 3600), v("ok", "Mitski - Nobody (Official Video)", "Mitski", 204), v("topic", "Nobody", "Mitski - Topic", 193)),
    "topic",
  );
  assert.equal(best(nobody, v("other", "Nobody", "Keith Sweat", 260)), undefined);
  assert.equal(best(nobody, v("cover", "Nobody - Mitski (cover)", "Someone", 193)), undefined);
  const maya = { title: "Lekaki He Maya", artist: "Kandara Band", seconds: 236 };
  assert.equal(best({ ...maya, artist: "Kandara" }, v("alike", "Lekaki Hey Maya - KANDARA | Official", "Kandara", 236)), "alike");
  assert.equal(best({ ...maya, artist: "Kandara" }, v("long", "Lekaki Hey Maya - KANDARA", "Kandara", 424)), undefined);
  assert.equal(best({ title: "Ko Hola Tyo", artist: "Sunil Giri", seconds: 280 }, v("two", "Sunil Giri - Timi Aauchauki Bhani (Ko Hola Tyo 2)", "Sunil Giri", 288)), undefined);
  // A film song uploaded by its label, without the singer's name.
  assert.equal(best({ title: "Tum Hi Ho", artist: "Mithoon, Arijit Singh", seconds: 262 }, v("film", "Tum Hi Ho Aashiqui 2 Full Song", "T-Series", 263)), "film");
});

test("takes the clutter out of YouTube titles", () => {
  assert.deepEqual(tidyTitle("The Weeknd - Starboy (Official Video)", "The Weeknd"), { title: "Starboy", artist: "The Weeknd" });
  assert.deepEqual(tidyTitle("Samarpan", "Sabin Rai - Topic"), { title: "Samarpan", artist: "Sabin Rai" });
  assert.deepEqual(tidyTitle("Maya (Live)", "X"), { title: "Maya (Live)", artist: "X" });
  assert.deepEqual(tidyTitle("DILRUBA - Dilfek | Rito Riba | Anshul Garg", "Play DMF"), { title: "DILRUBA - Dilfek", artist: "Play DMF" });
});

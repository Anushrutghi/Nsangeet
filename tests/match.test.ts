import assert from "node:assert/strict";
import { test } from "node:test";
import { matcher, parseList, spotifyPlaylistId, titleKey, youtubeId } from "../app/lib/match.ts";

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
  assert.equal(spotifyPlaylistId("https://open.spotify.com/playlist/37i9dQZF1DXcBWIGoYBM5M?si=1"), "37i9dQZF1DXcBWIGoYBM5M");
  assert.equal(spotifyPlaylistId("https://open.spotify.com.evil.com/playlist/37i9dQZF1DXcBWIGoYBM5M"), null);
});

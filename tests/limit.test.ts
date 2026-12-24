import assert from "node:assert/strict";
import { test } from "node:test";
import { Answers, limiter, lyricsKey } from "../app/lib/limit.ts";

test("one address can't ask without end, and others are not held up", () => {
  let now = 0;
  const tooMany = limiter(3, () => now);
  assert.deepEqual([1, 2, 3, 4].map(() => tooMany("a")), [false, false, false, true]);
  assert.equal(tooMany("b"), false);
  now = 61_000;
  assert.equal(tooMany("a"), false);
});

test("answers are few and don't last forever", () => {
  let now = 0;
  const kept = new Answers<number>(2, 1000, () => now);
  kept.set("a", 1);
  kept.set("b", 2);
  kept.set("c", 3);
  assert.deepEqual(["a", "b", "c"].map((k) => kept.get(k)), [null, 2, 3]);
  now = 1000;
  assert.equal(kept.get("c"), null);
});

test("one request can't choose the lyrics that others get", () => {
  const usual = lyricsKey("artist", "song", null, 200);
  assert.notEqual(lyricsKey("artist", "song", 666, 200), usual);
  assert.notEqual(lyricsKey("artist", "song", null, 260), usual);
  assert.equal(lyricsKey("artist", "song", null, 200.2), usual);
  assert.notEqual(lyricsKey("a|b", "c", null, null), lyricsKey("a", "b|c", null, null));
});

import assert from "node:assert/strict";
import test from "node:test";
import { edgeSpeed, followed, moved, placeOf, putBack } from "../app/lib/reorder.ts";

const list = (s: string) => [...s].map((id) => ({ id }));
const text = (l: { id: string }[] | null) => l?.map((x) => x.id).join("") ?? null;

test("a song moves from the top to the bottom and back", () => {
  const down = moved([..."abcde"], 0, 4);
  assert.equal(down.join(""), "bcdea");
  assert.equal(moved(down, 4, 0).join(""), "abcde");
  assert.equal(moved([..."abc"], 1, 7).join(""), "abc");
  assert.equal(putBack([..."acd"], 1, "b").join(""), "abcd");
});

test("a pulled row belongs to the nearest place", () => {
  assert.equal(placeOf(2, 30, 64, 10), 2);
  assert.equal(placeOf(2, 40, 64, 10), 3);
  assert.equal(placeOf(2, -9999, 64, 10), 0);
  assert.equal(placeOf(2, 9999, 64, 10), 9);
});

test("the list scrolls only near its edges, faster the closer", () => {
  assert.equal(edgeSpeed(300, 364, 0, 700), 0);
  assert.ok(edgeSpeed(10, 74, 0, 700) < edgeSpeed(60, 124, 0, 700));
  assert.ok(edgeSpeed(60, 124, 0, 700) < 0);
  assert.ok(edgeSpeed(630, 694, 0, 700) > edgeSpeed(560, 624, 0, 700));
});

test("the playing list follows changes, and the song that is on stays", () => {
  assert.equal(text(followed(list("abcd"), list("abcd"), list("bcda"), "a")), "bcda");
  assert.equal(text(followed(list("abcd"), list("abcd"), list("acd"), "a")), "acd");
  const kept = followed(list("abcd"), list("abcd"), list("acd"), "b");
  assert.equal(text(kept), "abcd");
  // It is still followed after that.
  assert.equal(text(followed(kept!, list("acd"), list("dac"), "b")), "dbac");
  assert.equal(followed(list("abxd"), list("abcd"), list("bacd"), "a"), null);
  assert.equal(followed(list("badc"), list("abcd"), list("bacd"), "a"), null);
});

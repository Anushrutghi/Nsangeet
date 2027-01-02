import assert from "node:assert/strict";
import { test } from "node:test";
import { ahead, type Plan } from "../app/lib/ahead.ts";

type T = { id: string };
const s = (ids: string) => [...ids].map((id) => ({ id }));
const ids = (l: T[]) => l.map((t) => t.id).join("");
const plan = (p: Partial<Plan<T>>) => ahead<T>({ now: { id: "b" }, queue: [], list: s("abcd"), shuffle: false, all: false, more: () => [], before: [], count: 8, ...p });

test("the queue first, then the rest of the list, then more like it", () => {
  assert.equal(ids(plan({ queue: s("xy") })), "xycd");
  assert.equal(ids(plan({ more: () => s("bmn") })), "cdmn");
});

test("after a song from the queue the list goes on where it was", () => {
  assert.equal(ids(plan({ now: { id: "x" }, anchor: "b" })), "cd");
  assert.equal(ids(plan({ now: { id: "x" } })), "abcd");
});

test("a short list that repeats fills the whole plan", () => {
  assert.equal(ids(plan({ all: true })), "cdabcdab");
  assert.equal(ids(plan({ all: true, list: s("b") })), "");
});

test("shuffle keeps its order, plays everything once, and never twice in a row", () => {
  const first = plan({ shuffle: true });
  assert.equal(first.length, 8);
  assert.deepEqual(ids(first).slice(0, 3).split("").sort(), ["a", "c", "d"]);
  for (let i = 1; i < first.length; i++) assert.notEqual(first[i].id, first[i - 1].id);
  const next = plan({ shuffle: true, now: first[0], before: first.slice(1) });
  assert.equal(next[0].id, first[1].id);
  assert.equal(ids(plan({ shuffle: true, list: s("b") })), "");
});

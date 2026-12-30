import assert from "node:assert/strict";
import { test } from "node:test";
import { LEAD, lineAt, shiftFor, stoppedAway, untilNext } from "../app/lib/timing.ts";

const lines = [1, 4, 4.5, 170].map((time) => ({ time, text: `line at ${time}` }));

test("lights the line that is sung", () => {
  assert.deepEqual([0, 1, 3.8, 4, 4.5, 999].map((t) => lineAt(lines, t)), [-1, 0, 0, 1, 2, 3]);
  assert.equal(lineAt([], 5), -1);
});

test("wakes exactly when the next line is due, at any speed", () => {
  assert.equal(Math.round(untilNext(lines, 0, 3.7, 1)), Math.round((0.3 - LEAD) * 1000));
  assert.equal(Math.round(untilNext(lines, 0, 3.7, 2)), Math.round(((0.3 - LEAD) * 1000) / 2));
  assert.equal(untilNext(lines, 2, 5, 1), 500);
  assert.equal(untilNext(lines, 3, 200, 1), 500);
});

test("following the timer shows every line within a few milliseconds", () => {
  for (const rate of [0.5, 1, 2]) {
    let t = 0;
    let shown = -1;
    while (shown < 2) {
      const i = lineAt(lines, t);
      if (i !== shown) {
        assert.ok(Math.abs(t + LEAD - lines[i].time) < 0.01, `line ${i} came at ${t}`);
        shown = i;
      }
      t += (untilNext(lines, i, t, rate) / 1000) * rate;
    }
  }
});

test("exact timing only counts for the video it was checked with", () => {
  const song = { sync: "exact", lyricOffset: 1.5, duration: 200 };
  assert.equal(shiftFor(song, lines, 200, 0), 1.5);
  assert.equal(shiftFor(song, lines, 200, 201), 1.5);
  // A backup upload with a 20 second intro.
  assert.equal(shiftFor(song, lines, 200, 220), 20);
  assert.equal(shiftFor({ sync: "approx", duration: 200 }, lines, 180, 200), 20);
  assert.equal(shiftFor({ sync: "approx", duration: 200 }, lines, 199, 200), 0);
});

test("notices a song that stopped behind a locked screen", () => {
  assert.equal(stoppedAway(60, 1), true);
  assert.equal(stoppedAway(60, 59), false);
  assert.equal(stoppedAway(60, 30, 0.5), false);
  assert.equal(stoppedAway(3, 0), false);
});

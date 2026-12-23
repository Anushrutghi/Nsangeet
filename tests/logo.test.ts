import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { test } from "node:test";
import { APP, logoInk, logoSvg, readLogo } from "../app/lib/logo.ts";

test("draws the logo in someone's own colors", () => {
  assert.deepEqual(readLogo(new URLSearchParams("from=ff8a3d&to=E8284F")), { from: "#ff8a3d", to: "#E8284F" });
  assert.equal(readLogo(new URLSearchParams('from=ff8a3d&to="/><x')), null);
  assert.equal(readLogo(new URLSearchParams("")), null);
  assert.equal(logoInk("#ff8a3d", "#e8284f"), "#ffffff");
  assert.equal(logoInk("#ffffff", "#00ffcc"), "#080b14");
  assert.match(logoSvg("#a78bfa", "#6d28d9"), /#a78bfa.*#6d28d9/);
});

test("the web app is described the same in every logo color", () => {
  const { icons, ...rest } = JSON.parse(readFileSync("public/manifest.webmanifest", "utf8"));
  assert.ok(icons.length > 0);
  assert.deepEqual(APP, rest);
});

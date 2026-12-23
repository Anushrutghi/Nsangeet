import assert from "node:assert/strict";
import { createHash } from "node:crypto";
import { readFileSync } from "node:fs";
import { test } from "node:test";

// The app refuses an update whose fingerprint is not the one in app.json.
test("app.json holds the fingerprint of the APK on the website", () => {
  const { sha256 } = JSON.parse(readFileSync("public/app.json", "utf8"));
  assert.equal(sha256, createHash("sha256").update(readFileSync("public/wubz.apk")).digest("hex"));
});

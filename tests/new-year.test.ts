import assert from "node:assert/strict";
import { test } from "node:test";
import { NEW_YEAR_START, NEW_YEAR_END, welcomeIsActive } from "../app/lib/new-year.ts";

test("New Year welcome is limited to Jan 1–7 in Nepal", () => {
  assert.equal(welcomeIsActive(NEW_YEAR_START - 1), false);
  assert.equal(welcomeIsActive(NEW_YEAR_START), true);
  assert.equal(welcomeIsActive(Date.parse("2027-01-07T23:59:59+05:45")), true);
  assert.equal(welcomeIsActive(NEW_YEAR_END), false);
});

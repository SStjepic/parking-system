import assert from "node:assert/strict";
import { describe, it } from "node:test";
import { AUTO_REDIRECT_SECONDS, secondsLeft } from "./autoRedirect.js";

describe("secondsLeft", () => {
  it("counts whole seconds to the deadline", () => {
    assert.equal(secondsLeft(10_000, 0), 10);
    assert.equal(secondsLeft(10_000, 4_000), 6);
  });

  it("rounds a started second up", () => {
    assert.equal(secondsLeft(10_000, 9_001), 1);
    assert.equal(secondsLeft(10_000, 9_999), 1);
  });

  it("is zero at and after the deadline", () => {
    assert.equal(secondsLeft(10_000, 10_000), 0);
    assert.equal(secondsLeft(10_000, 25_000), 0);
  });

  it("waits a few seconds, but not long enough to feel stuck", () => {
    assert.ok(AUTO_REDIRECT_SECONDS >= 5 && AUTO_REDIRECT_SECONDS <= 15);
  });
});

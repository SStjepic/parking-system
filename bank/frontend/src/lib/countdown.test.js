import assert from "node:assert/strict";
import { describe, it } from "node:test";
import { formatRemaining, remainingSeconds } from "./countdown.js";

const END = "2026-11-25T09:10:00Z";
const endMs = Date.parse(END);

describe("remainingSeconds", () => {
  it("counts the seconds until the expiry", () => {
    assert.equal(remainingSeconds(END, endMs - 90_000), 90);
  });

  it("rounds a started second up, so the form never looks expired early", () => {
    assert.equal(remainingSeconds(END, endMs - 1_500), 2);
    assert.equal(remainingSeconds(END, endMs - 1), 1);
  });

  it("is zero at and after the expiry", () => {
    assert.equal(remainingSeconds(END, endMs), 0);
    assert.equal(remainingSeconds(END, endMs + 60_000), 0);
  });

  it("is zero for a value that is not a date", () => {
    assert.equal(remainingSeconds("tomorrow", endMs), 0);
    assert.equal(remainingSeconds(undefined, endMs), 0);
  });
});

describe("formatRemaining", () => {
  it("formats minutes and seconds with leading zeros", () => {
    assert.equal(formatRemaining(0), "00:00");
    assert.equal(formatRemaining(9), "00:09");
    assert.equal(formatRemaining(61), "01:01");
    assert.equal(formatRemaining(600), "10:00");
    assert.equal(formatRemaining(3599), "59:59");
  });

  it("never shows a negative time", () => {
    assert.equal(formatRemaining(-5), "00:00");
  });
});

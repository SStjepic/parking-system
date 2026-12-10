import assert from "node:assert/strict";
import { describe, it } from "node:test";
import { shortenDisplayValue } from "./display.js";

describe("shortenDisplayValue", () => {
  it("keeps short values intact", () => {
    assert.equal(shortenDisplayValue("RSD account"), "RSD account");
  });

  it("shortens long values while preserving their start and end", () => {
    assert.equal(shortenDisplayValue("1234567890123456789012345678901234567890", 12), "12345…67890");
  });

  it("does not shorten unsupported values or invalid limits", () => {
    assert.equal(shortenDisplayValue(null), null);
    assert.equal(shortenDisplayValue("long", 2), "long");
  });
});
import assert from "node:assert/strict";
import { describe, it } from "node:test";
import { formatMoney, trimRate } from "./format.js";

describe("format", () => {
  it("shows the amount with its currency", () => {
    assert.equal(formatMoney("10.00", "EUR"), "10.00 EUR");
  });

  it("trims trailing zeros of a rate", () => {
    assert.equal(trimRate("117.50000000"), "117.5");
    assert.equal(trimRate("1.00000000"), "1");
    assert.equal(trimRate("0.50"), "0.5");
    assert.equal(trimRate("117.12345678"), "117.12345678");
  });

  it("leaves a rate without decimals alone", () => {
    assert.equal(trimRate("100"), "100");
  });
});

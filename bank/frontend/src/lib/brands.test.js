import assert from "node:assert/strict";
import { describe, it } from "node:test";
import { detectBrand } from "./brands.js";

describe("detectBrand", () => {
  it("recognizes Visa by the first digit", () => {
    assert.equal(detectBrand("4"), "VISA");
    assert.equal(detectBrand("4111 1111 1111 1111"), "VISA");
  });

  it("recognizes Mastercard in both ranges", () => {
    assert.equal(detectBrand("51"), "MASTERCARD");
    assert.equal(detectBrand("5555555555554444"), "MASTERCARD");
    assert.equal(detectBrand("2221"), "MASTERCARD");
    assert.equal(detectBrand("2720999999999996"), "MASTERCARD");
  });

  it("recognizes DinaCard", () => {
    assert.equal(detectBrand("9891"), "DINACARD");
    assert.equal(detectBrand("9891 0012 3456 7890"), "DINACARD");
  });

  it("does not guess from an incomplete prefix", () => {
    for (const value of [
      "",
      "5",
      "56",
      "222",
      "2721",
      "98",
      "989",
      "3782",
      "1234",
    ]) {
      assert.equal(detectBrand(value), null, `should be unknown: ${value}`);
    }
  });

  it("ignores everything that is not a digit", () => {
    assert.equal(detectBrand("4a1-1"), "VISA");
    assert.equal(detectBrand(undefined), null);
    assert.equal(detectBrand(null), null);
  });
});

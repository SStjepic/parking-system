import assert from "node:assert/strict";
import { describe, it } from "node:test";
import { isValidLuhn } from "./luhn.js";

describe("isValidLuhn", () => {
  it("accepts numbers with a correct check digit", () => {
    for (const pan of [
      "4111111111111111",
      "4012888888881881",
      "5555555555554444",
      "5105105105105100",
      "2223003122003222",
      "2221001234567896",
      "9891001234567890",
      "378282246310005",
    ]) {
      assert.equal(isValidLuhn(pan), true, pan);
    }
  });

  it("rejects a changed digit", () => {
    assert.equal(isValidLuhn("4111111111111112"), false);
    assert.equal(isValidLuhn("5555555555554445"), false);
    assert.equal(isValidLuhn("9891001234567891"), false);
  });

  it("rejects input that is not only digits", () => {
    for (const value of [
      "",
      "1",
      "4111 1111 1111 1111",
      "41111111111111a1",
      null,
      undefined,
      4111111111111111,
    ]) {
      assert.equal(isValidLuhn(value), false, String(value));
    }
  });
});

import assert from "node:assert/strict";
import { describe, it } from "node:test";
import { formatExpiry, formatPan, formatSecurityCode } from "./inputMasks.js";

describe("formatPan", () => {
  it("groups the digits by four", () => {
    assert.equal(formatPan("4111111111111111"), "4111 1111 1111 1111");
    assert.equal(formatPan("41111"), "4111 1");
    assert.equal(formatPan("4111"), "4111");
    assert.equal(formatPan("4"), "4");
    assert.equal(formatPan(""), "");
  });

  it("accepts a pasted number with spaces or dashes", () => {
    assert.equal(formatPan("4111-1111-1111-1111"), "4111 1111 1111 1111");
    assert.equal(formatPan("4111 1111 1111 1111"), "4111 1111 1111 1111");
  });

  it("drops everything that is not a digit and keeps at most 16 digits", () => {
    assert.equal(formatPan("4a1b1c1"), "4111");
    assert.equal(formatPan("41111111111111112222"), "4111 1111 1111 1111");
    assert.equal(formatPan(undefined), "");
  });

  it("is stable when applied again", () => {
    const once = formatPan("4111111111111111");
    assert.equal(formatPan(once), once);
  });
});

describe("formatExpiry", () => {
  it("adds the slash after the third digit", () => {
    assert.equal(formatExpiry("1"), "1");
    assert.equal(formatExpiry("12"), "12");
    assert.equal(formatExpiry("123"), "12/3");
    assert.equal(formatExpiry("1228"), "12/28");
  });

  it("keeps a typed slash and lets the customer delete it", () => {
    assert.equal(formatExpiry("12/28"), "12/28");
    assert.equal(formatExpiry("12/"), "12");
    assert.equal(formatExpiry("12/2"), "12/2");
  });

  it("turns a first digit from 2 to 9 into a month", () => {
    assert.equal(formatExpiry("3"), "03");
    assert.equal(formatExpiry("2"), "02");
    assert.equal(formatExpiry("9"), "09");
    assert.equal(formatExpiry("0"), "0");
    assert.equal(formatExpiry("1"), "1");
    assert.equal(formatExpiry("05"), "05");
  });

  it("does not stop an invalid month; the validator reports it", () => {
    assert.equal(formatExpiry("13"), "13");
    assert.equal(formatExpiry("99999"), "99/99");
  });

  it("understands a pasted four digit year", () => {
    assert.equal(formatExpiry("12/2028"), "12/28");
    assert.equal(formatExpiry("1/2028"), "01/28");
    assert.equal(formatExpiry("12-2028"), "12/28");
  });

  it("handles empty and odd input", () => {
    assert.equal(formatExpiry(""), "");
    assert.equal(formatExpiry(undefined), "");
    assert.equal(formatExpiry("ab"), "");
  });

  it("is stable when applied again", () => {
    for (const value of ["", "1", "12", "12/2", "12/28", "03"]) {
      assert.equal(
        formatExpiry(formatExpiry(value)),
        formatExpiry(value),
        value,
      );
    }
  });
});

describe("formatSecurityCode", () => {
  it("keeps three digits at most", () => {
    assert.equal(formatSecurityCode("123"), "123");
    assert.equal(formatSecurityCode("1234"), "123");
    assert.equal(formatSecurityCode("1a2"), "12");
    assert.equal(formatSecurityCode(undefined), "");
  });
});

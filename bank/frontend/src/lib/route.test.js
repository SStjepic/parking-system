import assert from "node:assert/strict";
import { describe, it } from "node:test";
import { parsePaymentId } from "./route.js";

describe("parsePaymentId", () => {
  it("returns the payment ID of a payment page", () => {
    assert.equal(
      parsePaymentId("/pay/efbx5BGAH1B_u2TyRQ2mzi3Nx1SU25NJkIj6a8biOhg"),
      "efbx5BGAH1B_u2TyRQ2mzi3Nx1SU25NJkIj6a8biOhg",
    );
    assert.equal(parsePaymentId("/pay/abc-DEF_123"), "abc-DEF_123");
  });

  it("accepts one trailing slash", () => {
    assert.equal(parsePaymentId("/pay/abc/"), "abc");
  });

  it("rejects everything else", () => {
    for (const path of [
      "/",
      "",
      "/pay",
      "/pay/",
      "/pay/abc/card",
      "/pay/a b",
      "/pay/a.b",
      "/other/abc",
      "/pay/" + "x".repeat(65),
      "/pay/../etc",
      "//pay/abc",
    ]) {
      assert.equal(parsePaymentId(path), null, `should be rejected: ${path}`);
    }
  });

  it("rejects values that are not strings", () => {
    assert.equal(parsePaymentId(undefined), null);
    assert.equal(parsePaymentId(null), null);
    assert.equal(parsePaymentId(42), null);
  });
});

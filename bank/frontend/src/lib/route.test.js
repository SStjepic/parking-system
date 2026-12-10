import assert from "node:assert/strict";
import { describe, it } from "node:test";
import { isCustomerPortalPath, isEmployeePortalPath, parsePaymentId } from "./route.js";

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

describe("isEmployeePortalPath", () => {
  it("accepts the employee portal root with an optional trailing slash", () => {
    assert.equal(isEmployeePortalPath("/employee"), true);
    assert.equal(isEmployeePortalPath("/employee/"), true);
  });

  it("does not match other routes or non-string values", () => {
    for (const path of ["/", "/employee/login", "/employees", "/pay/abc", undefined, null]) {
      assert.equal(isEmployeePortalPath(path), false);
    }
  });
});

describe("isCustomerPortalPath", () => {
  it("accepts the customer portal root with an optional trailing slash", () => {
    assert.equal(isCustomerPortalPath("/customer"), true);
    assert.equal(isCustomerPortalPath("/customer/"), true);
  });

  it("does not match payment, employee or nested routes", () => {
    for (const path of ["/", "/customers", "/customer/login", "/employee", "/pay/abc", undefined, null]) {
      assert.equal(isCustomerPortalPath(path), false);
    }
  });
});

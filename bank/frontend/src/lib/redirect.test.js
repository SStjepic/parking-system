import assert from "node:assert/strict";
import { describe, it } from "node:test";
import { isSafeRedirect } from "./redirect.js";

describe("isSafeRedirect", () => {
  it("accepts http and https addresses", () => {
    assert.equal(
      isSafeRedirect("http://localhost:5173/payments/return?stan=S1"),
      true,
    );
    assert.equal(isSafeRedirect("https://psp.example.com/return"), true);
  });

  it("rejects dangerous or malformed addresses", () => {
    for (const url of [
      "javascript:alert(1)",
      "data:text/html,x",
      "ftp://example.com/x",
      "//evil.example.com/x",
      "/relative",
      "http://user:secret@example.com/x",
      "not a url",
      "",
      null,
      undefined,
      42,
      "http://example.com/" + "a".repeat(2100),
    ]) {
      assert.equal(
        isSafeRedirect(url),
        false,
        `should be rejected: ${String(url).slice(0, 40)}`,
      );
    }
  });
});

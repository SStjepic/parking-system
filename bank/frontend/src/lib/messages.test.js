import assert from "node:assert/strict";
import { describe, it } from "node:test";
import { messageForError, messages } from "./messages.js";

describe("messageForError", () => {
  it("has a title and a text for every kind of error", () => {
    for (const kind of [
      "not_found",
      "gone",
      "network",
      "server",
      "bad_request",
      "validation",
      "unknown",
    ]) {
      const message = messageForError(kind);
      assert.ok(message.title.length > 0, kind);
      assert.ok(message.text.length > 0, kind);
    }
  });

  it("maps the known kinds to their own messages", () => {
    assert.equal(messageForError("not_found"), messages.notFound);
    assert.equal(messageForError("gone"), messages.gone);
    assert.equal(messageForError("network"), messages.network);
  });

  it("falls back to the generic server message", () => {
    assert.equal(messageForError("anything else"), messages.server);
    assert.equal(messageForError(undefined), messages.server);
  });
});

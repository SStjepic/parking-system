import assert from "node:assert/strict";
import { describe, it } from "node:test";
import {
  fieldMessage,
  messageForError,
  messages,
  resultMessage,
} from "./messages.js";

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

describe("resultMessage", () => {
  it("reports a successful payment", () => {
    assert.equal(
      resultMessage({ outcome: "SUCCESS", reason: null }),
      messages.result.success,
    );
  });

  it("distinguishes card data from missing funds", () => {
    assert.equal(
      resultMessage({ outcome: "FAILED", reason: "CARD_DATA" }),
      messages.result.cardData,
    );
    assert.equal(
      resultMessage({ outcome: "FAILED", reason: "INSUFFICIENT_FUNDS" }),
      messages.result.insufficientFunds,
    );
  });

  it("uses a generic message for any other failure", () => {
    assert.equal(
      resultMessage({ outcome: "FAILED", reason: "SOMETHING_NEW" }),
      messages.result.failed,
    );
    assert.equal(
      resultMessage({ outcome: "FAILED", reason: null }),
      messages.result.failed,
    );
    assert.equal(resultMessage(undefined), messages.result.failed);
  });
});

describe("fieldMessage", () => {
  it("has its own text for each card field", () => {
    for (const field of ["pan", "expiry", "securityCode", "cardHolderName"]) {
      assert.ok(fieldMessage(field).length > 0, field);
    }
  });

  it("has nothing for a field it does not know", () => {
    assert.equal(fieldMessage("somethingElse"), null);
  });
});

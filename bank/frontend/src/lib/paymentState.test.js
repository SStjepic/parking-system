import assert from "node:assert/strict";
import { describe, it } from "node:test";
import { ApiError } from "../api/apiError.js";
import { IDLE, stateForError } from "./paymentState.js";

describe("stateForError", () => {
  it("keeps the form and shows the fields the bank rejected", () => {
    const state = stateForError(
      new ApiError("validation", { status: 400, fieldErrors: { pan: "x" } }),
    );
    assert.deepEqual(state, {
      status: "idle",
      fieldErrors: { pan: "x" },
      notice: null,
    });
  });

  it("keeps the form with a general notice when no field is named", () => {
    const state = stateForError(new ApiError("validation", { status: 400 }));
    assert.equal(state.status, "idle");
    assert.equal(state.notice, "invalid");
  });

  it("keeps the form after a lost connection, because the attempt may not have been used", () => {
    const state = stateForError(new ApiError("network"));
    assert.deepEqual(state, {
      status: "idle",
      fieldErrors: {},
      notice: "network",
    });
  });

  it("replaces the form when the form is gone or unknown", () => {
    assert.deepEqual(stateForError(new ApiError("gone", { status: 410 })), {
      status: "error",
      kind: "gone",
    });
    assert.deepEqual(
      stateForError(new ApiError("not_found", { status: 404 })),
      { status: "error", kind: "not_found" },
    );
  });

  it("replaces the form after a server error, because the attempt may have been used", () => {
    assert.deepEqual(stateForError(new ApiError("server", { status: 500 })), {
      status: "error",
      kind: "server",
    });
    assert.deepEqual(
      stateForError(new ApiError("bad_request", { status: 401 })),
      { status: "error", kind: "server" },
    );
  });

  it("treats anything unexpected as a server error", () => {
    assert.deepEqual(stateForError(new Error("boom")), {
      status: "error",
      kind: "server",
    });
    assert.deepEqual(stateForError(undefined), {
      status: "error",
      kind: "server",
    });
  });

  it("starts idle", () => {
    assert.deepEqual(IDLE, { status: "idle", fieldErrors: {}, notice: null });
  });
});

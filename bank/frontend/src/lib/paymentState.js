export const IDLE = { status: "idle", fieldErrors: {}, notice: null };

export function stateForError(error) {
  const kind = error?.kind;
  if (kind === "validation") {
    const fieldErrors = error.fieldErrors ?? {};
    return {
      status: "idle",
      fieldErrors,
      notice: Object.keys(fieldErrors).length > 0 ? null : "invalid",
    };
  }
  if (kind === "network") {
    return { status: "idle", fieldErrors: {}, notice: "network" };
  }
  if (kind === "gone" || kind === "not_found") {
    return { status: "error", kind };
  }
  return { status: "error", kind: "server" };
}

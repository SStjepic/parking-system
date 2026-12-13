// kind: "validation" | "not_found" | "gone" | "network" | "server" | "bad_request"
export class ApiError extends Error {
  constructor(kind, { status = 0, fieldErrors = {} } = {}) {
    super(kind);
    this.name = "ApiError";
    this.kind = kind;
    this.status = status;
    this.fieldErrors = fieldErrors;
  }
}

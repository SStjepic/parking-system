const TIMEOUT_MS = 15000;
const TOKEN_PHASES = new Set(["PASSWORD_CHANGE", "MFA_SETUP", "MFA_PENDING", "FULL"]);

export class EmployeeApiError extends Error {
  constructor(status, data = null) {
    super(typeof data?.message === "string" ? data.message : "Zahtev nije uspeo.");
    this.name = "EmployeeApiError";
    this.status = status;
    this.code = typeof data?.code === "string" ? data.code : null;
    this.fieldErrors = stringMap(data?.errors);
  }
}

function stringMap(value) {
  if (!value || typeof value !== "object" || Array.isArray(value)) {
    return {};
  }
  return Object.fromEntries(
    Object.entries(value).filter(([, message]) => typeof message === "string"),
  );
}

function isRecord(value) {
  return value !== null && typeof value === "object" && !Array.isArray(value);
}

function requireTokenResponse(data) {
  if (
    !isRecord(data) ||
    typeof data.token !== "string" ||
    !TOKEN_PHASES.has(data.phase) ||
    typeof data.expiresAt !== "string"
  ) {
    throw new EmployeeApiError(200);
  }
  return data;
}

async function readJson(response) {
  try {
    return await response.json();
  } catch {
    return null;
  }
}

async function request(path, { method = "GET", body, token, stepUpCode, idempotencyKey, signal } = {}) {
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), TIMEOUT_MS);
  const onAbort = () => controller.abort();
  signal?.addEventListener("abort", onAbort);
  if (signal?.aborted) {
    controller.abort();
  }

  const headers = { Accept: "application/json" };
  if (body !== undefined) {
    headers["Content-Type"] = "application/json";
  }
  if (token) {
    headers.Authorization = `Bearer ${token}`;
  }
  if (stepUpCode) {
    headers["X-Step-Up-Code"] = stepUpCode;
  }
  if (idempotencyKey) {
    headers["Idempotency-Key"] = idempotencyKey;
  }

  let response;
  try {
    response = await globalThis.fetch(path, {
      method,
      headers,
      body: body === undefined ? undefined : JSON.stringify(body),
      credentials: "omit",
      cache: "no-store",
      referrerPolicy: "no-referrer",
      signal: controller.signal,
    });
  } catch (cause) {
    if (signal?.aborted) {
      throw cause;
    }
    throw new EmployeeApiError(0, { message: "Nije moguće povezati se sa bankom." });
  } finally {
    clearTimeout(timer);
    signal?.removeEventListener("abort", onAbort);
  }

  const data = response.status === 204 ? null : await readJson(response);
  if (!response.ok) {
    throw new EmployeeApiError(response.status, data);
  }
  return data;
}

function withToken(path, token, options = {}) {
  return request(path, { ...options, token });
}

export async function loginEmployee(email, password) {
  return requireTokenResponse(
    await request("/api/employee/auth/login", {
      method: "POST",
      body: { email, password },
    }),
  );
}

export async function changeEmployeePassword(token, currentPassword, newPassword) {
  return requireTokenResponse(
    await withToken("/api/employee/auth/password", token, {
      method: "POST",
      body: { currentPassword, newPassword },
    }),
  );
}

export async function setupEmployeeMfa(token) {
  const data = await withToken("/api/employee/auth/mfa/setup", token, { method: "POST" });
  if (!isRecord(data) || typeof data.secret !== "string" || typeof data.otpauthUri !== "string") {
    throw new EmployeeApiError(200);
  }
  return data;
}

async function submitMfaCode(token, action, code) {
  return requireTokenResponse(
    await withToken(`/api/employee/auth/mfa/${action}`, token, {
      method: "POST",
      body: { code },
    }),
  );
}

export function confirmEmployeeMfa(token, code) {
  return submitMfaCode(token, "confirm", code);
}

export function verifyEmployeeMfa(token, code) {
  return submitMfaCode(token, "verify", code);
}

export async function fetchEmployeeProfile(token, { signal } = {}) {
  const data = await withToken("/api/employee/me", token, { signal });
  if (
    !isRecord(data) ||
    typeof data.email !== "string" ||
    typeof data.fullName !== "string" ||
    !["ADMIN", "EMPLOYEE"].includes(data.role) ||
    typeof data.mfaEnabled !== "boolean"
  ) {
    throw new EmployeeApiError(200);
  }
  return data;
}

export async function listEmployees(token, { signal } = {}) {
  const data = await withToken("/api/admin/employees", token, { signal });
  if (!Array.isArray(data)) {
    throw new EmployeeApiError(200);
  }
  return data;
}

export async function listCustomerDirectory(token, { page = 0, size = 20, q = "", type = "", signal } = {}) {
  const params = new URLSearchParams({ page: String(page), size: String(size) });
  if (q.trim()) {
    params.set("q", q.trim());
  }
  if (type) {
    params.set("type", type);
  }
  const data = await withToken(`/api/employee/customers?${params}`, token, { signal });
  if (
    !isRecord(data) ||
    !Array.isArray(data.items) ||
    !Number.isInteger(data.page) ||
    !Number.isInteger(data.size) ||
    !Number.isInteger(data.totalPages) ||
    typeof data.totalElements !== "number" ||
    typeof data.hasNext !== "boolean"
  ) {
    throw new EmployeeApiError(200);
  }
  return data;
}

export function depositToAccount(token, accountId, deposit, { idempotencyKey, stepUpCode } = {}) {
  return withToken(`/api/employee/accounts/${encodeURIComponent(accountId)}/deposits`, token, {
    method: "POST",
    body: deposit,
    idempotencyKey,
    stepUpCode,
  });
}

export function createEmployee(token, stepUpCode, employee) {
  return withToken("/api/admin/employees", token, {
    method: "POST",
    stepUpCode,
    body: employee,
  });
}

export function setEmployeeStatus(token, employeeId, active, stepUpCode) {
  const action = active ? "activate" : "deactivate";
  return withToken(`/api/admin/employees/${encodeURIComponent(employeeId)}/${action}`, token, {
    method: "POST",
    stepUpCode,
  });
}

export function resetEmployeePassword(token, employeeId, stepUpCode) {
  return withToken(
    `/api/admin/employees/${encodeURIComponent(employeeId)}/password-reset`,
    token,
    { method: "POST", stepUpCode },
  );
}

export function resetEmployeeMfa(token, employeeId, stepUpCode) {
  return withToken(
    `/api/admin/employees/${encodeURIComponent(employeeId)}/mfa-reset`,
    token,
    { method: "POST", stepUpCode },
  );
}

export function openPersonalAccount(token, customer) {
  return withToken("/api/employee/customers", token, {
    method: "POST",
    body: customer,
  });
}

export function openBusinessAccount(token, business) {
  return withToken("/api/employee/businesses", token, {
    method: "POST",
    body: business,
  });
}

export function issueCard(token, accountId, brand, idempotencyKey) {
  return withToken(
    `/api/employee/accounts/${encodeURIComponent(accountId)}/cards`,
    token,
    {
      method: "POST",
      idempotencyKey,
      body: { brand },
    },
  );
}

export function registerMerchant(token, stepUpCode, merchant) {
  return withToken("/api/admin/merchants", token, {
    method: "POST",
    stepUpCode,
    body: merchant,
  });
}

export function rotateMerchantKey(token, stepUpCode, merchantId) {
  return withToken(
    `/api/admin/merchants/${encodeURIComponent(merchantId)}/key-rotation`,
    token,
    { method: "POST", stepUpCode },
  );
}
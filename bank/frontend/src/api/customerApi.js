const TIMEOUT_MS = 15000;
const TOKEN_PHASES = new Set(["PASSWORD_CHANGE", "MFA_SETUP", "MFA_PENDING", "FULL"]);

export class CustomerApiError extends Error {
  constructor(status, data = null) {
    super(typeof data?.message === "string" ? data.message : "Zahtev nije uspeo.");
    this.name = "CustomerApiError";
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
    throw new CustomerApiError(200);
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

async function request(path, { method = "POST", body, token, signal } = {}) {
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
    throw new CustomerApiError(0, { message: "Nije moguće povezati se sa bankom." });
  } finally {
    clearTimeout(timer);
    signal?.removeEventListener("abort", onAbort);
  }

  const data = response.status === 204 ? null : await readJson(response);
  if (!response.ok) {
    throw new CustomerApiError(response.status, data);
  }
  return data;
}

function withToken(path, token, body) {
  return request(path, { token, body });
}

export async function loginCustomer(email, password) {
  return requireTokenResponse(
    await request("/api/customer/auth/login", { body: { email, password } }),
  );
}

export async function changeCustomerPassword(token, currentPassword, newPassword) {
  return requireTokenResponse(
    await withToken("/api/customer/auth/password", token, { currentPassword, newPassword }),
  );
}

export async function setupCustomerMfa(token) {
  const data = await withToken("/api/customer/auth/mfa/setup", token);
  if (!isRecord(data) || typeof data.secret !== "string" || typeof data.otpauthUri !== "string") {
    throw new CustomerApiError(200);
  }
  return data;
}

export async function confirmCustomerMfa(token, code) {
  return requireTokenResponse(
    await withToken("/api/customer/auth/mfa/confirm", token, { code }),
  );
}

export async function verifyCustomerMfa(token, code) {
  return requireTokenResponse(
    await withToken("/api/customer/auth/mfa/verify", token, { code }),
  );
}

export async function fetchCustomerProfile(token, { signal } = {}) {
  const data = await request("/api/customer/me", { method: "GET", token, signal });
  if (!isRecord(data) || typeof data.fullName !== "string" || !data.fullName.trim()
      || typeof data.email !== "string") {
    throw new CustomerApiError(200, { message: "Podaci klijenta nisu ispravni. Pokušajte ponovo." });
  }
  return data;
}

function isMoney(value) {
  return typeof value === "number" && Number.isFinite(value) && value >= 0
    || typeof value === "string" && /^\d+(?:\.\d+)?$/.test(value);
}

export async function fetchCustomerAccounts(token, { signal } = {}) {
  const data = await request("/api/customer/accounts", { method: "GET", token, signal });
  if (!Array.isArray(data) || !data.every((account) => isRecord(account)
      && typeof account.id === "string" && typeof account.accountNumber === "string"
      && typeof account.currency === "string" && /^[A-Z]{3}$/.test(account.currency)
      && isMoney(account.balance) && isMoney(account.availableBalance))) {
    throw new CustomerApiError(200, { message: "Podaci računa nisu ispravni. Pokušajte ponovo." });
  }
  return data;
}

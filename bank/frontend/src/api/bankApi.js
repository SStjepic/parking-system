import { ApiError } from "./apiError.js";

const BASE = "/api/bank/pay";
const TIMEOUT_MS = 15000;

function pathFor(paymentId, suffix = "") {
  return `${BASE}/${encodeURIComponent(paymentId)}${suffix}`;
}

function isObject(value) {
  return value !== null && typeof value === "object";
}

function isFormView(data) {
  return (
    isObject(data) &&
    [
      "sellerName",
      "amount",
      "currency",
      "amountRsd",
      "exchangeRate",
      "expiresAt",
    ].every((key) => typeof data[key] === "string") &&
    Array.isArray(data.acceptedBrands)
  );
}

function isPaymentResult(data) {
  return (
    isObject(data) &&
    (data.outcome === "SUCCESS" || data.outcome === "FAILED") &&
    (data.reason === null ||
      data.reason === undefined ||
      typeof data.reason === "string") &&
    typeof data.redirectUrl === "string"
  );
}

function toApiError(status, data) {
  if (status === 400) {
    const errors = isObject(data) && isObject(data.errors) ? data.errors : {};
    const fieldErrors = Object.fromEntries(
      Object.entries(errors).filter(
        ([, message]) => typeof message === "string",
      ),
    );
    return new ApiError("validation", { status, fieldErrors });
  }
  if (status === 404) return new ApiError("not_found", { status });
  if (status === 410) return new ApiError("gone", { status });
  if (status >= 500) return new ApiError("server", { status });
  return new ApiError("bad_request", { status });
}

async function readJson(response) {
  try {
    return await response.json();
  } catch {
    return null;
  }
}

async function request(url, { method, body, signal } = {}) {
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

  let response;
  try {
    response = await globalThis.fetch(url, {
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
    throw new ApiError("network");
  } finally {
    clearTimeout(timer);
    signal?.removeEventListener("abort", onAbort);
  }

  const data = await readJson(response);
  if (!response.ok) {
    throw toApiError(response.status, data);
  }
  return data;
}

// GET /api/bank/pay/{paymentId}: what the payment page shows.
export async function fetchPaymentForm(paymentId, { signal } = {}) {
  const data = await request(pathFor(paymentId), { method: "GET", signal });
  if (!isFormView(data)) {
    throw new ApiError("server");
  }
  return data;
}

export function qrImageUrl(paymentId) {
  return pathFor(paymentId, '/qr.png');
}

export async function fetchQrStatus(paymentId, { signal } = {}) {
  const data = await request(pathFor(paymentId, '/qr/status'), { method: 'GET', signal });
  if (!isObject(data) || !['CREATED', 'RESERVED', 'FAILED', 'EXPIRED', 'REVERSED'].includes(data.status)
      || typeof data.redirectUrl !== 'string') throw new ApiError('server');
  return data;
}

// POST /api/bank/pay/{paymentId}/card: the one allowed attempt.
export async function submitCardPayment(paymentId, card, { signal } = {}) {
  const body = {
    pan: card.pan,
    expiry: card.expiry,
    securityCode: card.securityCode,
    cardHolderName: card.cardHolderName,
  };
  const data = await request(pathFor(paymentId, "/card"), {
    method: "POST",
    body,
    signal,
  });
  if (!isPaymentResult(data)) {
    throw new ApiError("server");
  }
  return {
    outcome: data.outcome,
    reason: data.reason ?? null,
    redirectUrl: data.redirectUrl,
  };
}

import assert from "node:assert/strict";
import { afterEach, describe, it, mock } from "node:test";
import { ApiError } from "./apiError.js";
import { fetchPaymentForm, submitCardPayment, fetchQrStatus, qrImageUrl } from "./bankApi.js";

const originalFetch = globalThis.fetch;
const calls = [];

function stubFetch(handler) {
  calls.length = 0;
  globalThis.fetch = (url, init) => {
    calls.push({ url, init });
    return handler(url, init);
  };
}

function json(status, body) {
  return Promise.resolve(
    new Response(JSON.stringify(body), {
      status,
      headers: { "Content-Type": "application/json" },
    }),
  );
}

const FORM = {
  sellerName: "Dev Parking Service",
  amount: "10.00",
  currency: "EUR",
  amountRsd: "1175.00",
  exchangeRate: "117.50000000",
  expiresAt: "2026-11-25T09:10:00Z",
  acceptedBrands: ["VISA", "MASTERCARD", "DINACARD"],
};

const CARD = {
  pan: "4111111111111111",
  expiry: "12/30",
  securityCode: "123",
  cardHolderName: "Petar Petrovic",
};

const SUCCESS = {
  outcome: "SUCCESS",
  reason: null,
  redirectUrl: "http://localhost:5173/payments/return?stan=S1",
};

afterEach(() => {
  globalThis.fetch = originalFetch;
  mock.timers.reset();
});

describe("fetchPaymentForm", () => {
  it("asks for the form with a plain GET, without cookies, cache or referrer", async () => {
    stubFetch(() => json(200, FORM));

    const form = await fetchPaymentForm("abc_DEF-123");

    assert.deepEqual(form, FORM);
    assert.equal(calls[0].url, "/api/bank/pay/abc_DEF-123");
    assert.equal(calls[0].init.method, "GET");
    assert.equal(calls[0].init.credentials, "omit");
    assert.equal(calls[0].init.cache, "no-store");
    assert.equal(calls[0].init.referrerPolicy, "no-referrer");
    assert.equal(calls[0].init.body, undefined);
  });

  it("encodes the payment ID", async () => {
    stubFetch(() => json(200, FORM));
    await fetchPaymentForm("a/b?c");
    assert.equal(calls[0].url, "/api/bank/pay/a%2Fb%3Fc");
  });

  it("maps statuses to kinds of errors", async () => {
    const expected = [
      [404, "not_found"],
      [410, "gone"],
      [500, "server"],
      [503, "server"],
      [401, "bad_request"],
      [418, "bad_request"],
    ];
    for (const [status, kind] of expected) {
      stubFetch(() => json(status, { message: "irrelevant" }));
      await assert.rejects(
        fetchPaymentForm("abc"),
        (error) =>
          error instanceof ApiError &&
          error.kind === kind &&
          error.status === status,
        `${status} -> ${kind}`,
      );
    }
  });

  it("treats an unusable successful answer as a server error", async () => {
    stubFetch(() => json(200, {}));
    await assert.rejects(
      fetchPaymentForm("abc"),
      (error) => error.kind === "server",
    );

    stubFetch(() => Promise.resolve(new Response("not json", { status: 200 })));
    await assert.rejects(
      fetchPaymentForm("abc"),
      (error) => error.kind === "server",
    );
  });

  it("reports a lost connection as a network error", async () => {
    stubFetch(() => Promise.reject(new TypeError("Failed to fetch")));
    await assert.rejects(
      fetchPaymentForm("abc"),
      (error) => error instanceof ApiError && error.kind === "network",
    );
  });

  it("lets a cancellation by the caller through untouched", async () => {
    const controller = new AbortController();
    stubFetch(
      (url, init) =>
        new Promise((resolve, reject) => {
          init.signal.addEventListener("abort", () =>
            reject(new DOMException("Aborted", "AbortError")),
          );
        }),
    );

    const pending = fetchPaymentForm("abc", { signal: controller.signal });
    controller.abort();

    await assert.rejects(
      pending,
      (error) => error.name === "AbortError" && !(error instanceof ApiError),
    );
  });

  it("turns a timeout into a network error", async () => {
    mock.timers.enable({ apis: ["setTimeout"] });
    stubFetch(
      (url, init) =>
        new Promise((resolve, reject) => {
          init.signal.addEventListener("abort", () =>
            reject(new DOMException("Aborted", "AbortError")),
          );
        }),
    );

    const pending = fetchPaymentForm("abc");
    mock.timers.tick(20000);

    await assert.rejects(
      pending,
      (error) => error instanceof ApiError && error.kind === "network",
    );
  });

  it("never copies the server's message into the error", async () => {
    stubFetch(() =>
      json(500, { code: 500, message: "secret internal detail" }),
    );
    await assert.rejects(
      fetchPaymentForm("abc"),
      (error) => !error.message.includes("secret"),
    );
  });
});

describe("submitCardPayment", () => {
  it("posts exactly the four card fields as JSON", async () => {
    stubFetch(() => json(200, SUCCESS));

    const result = await submitCardPayment("abc", {
      ...CARD,
      extra: "must not be sent",
    });

    assert.equal(calls[0].url, "/api/bank/pay/abc/card");
    assert.equal(calls[0].init.method, "POST");
    assert.equal(calls[0].init.headers["Content-Type"], "application/json");
    assert.equal(calls[0].init.credentials, "omit");
    assert.deepEqual(JSON.parse(calls[0].init.body), CARD);
    assert.deepEqual(result, SUCCESS);
  });

  it("returns a failed payment together with its reason", async () => {
    stubFetch(() =>
      json(200, {
        outcome: "FAILED",
        reason: "CARD_DATA",
        redirectUrl: "http://x.example/r?stan=S1",
      }),
    );
    const result = await submitCardPayment("abc", CARD);
    assert.equal(result.outcome, "FAILED");
    assert.equal(result.reason, "CARD_DATA");
  });

  it("keeps only text messages of field errors", async () => {
    stubFetch(() =>
      json(400, {
        code: 400,
        message: "Validation failed",
        errors: {
          pan: "Card number is not valid",
          expiry: 5,
          securityCode: null,
        },
      }),
    );

    await assert.rejects(submitCardPayment("abc", CARD), (error) => {
      assert.equal(error.kind, "validation");
      assert.deepEqual(error.fieldErrors, { pan: "Card number is not valid" });
      return true;
    });
  });

  it("reports a malformed request as a validation error without fields", async () => {
    stubFetch(() =>
      json(400, { code: 400, message: "Bad Request", errors: {} }),
    );
    await assert.rejects(
      submitCardPayment("abc", CARD),
      (error) =>
        error.kind === "validation" &&
        Object.keys(error.fieldErrors).length === 0,
    );
  });

  it("reports a form that is no longer valid", async () => {
    stubFetch(() => json(410, { code: 410, message: "Gone" }));
    await assert.rejects(
      submitCardPayment("abc", CARD),
      (error) => error.kind === "gone",
    );
  });

  it("rejects an answer of an unknown shape", async () => {
    stubFetch(() =>
      json(200, {
        outcome: "MAYBE",
        reason: null,
        redirectUrl: "http://x.example",
      }),
    );
    await assert.rejects(
      submitCardPayment("abc", CARD),
      (error) => error.kind === "server",
    );

    stubFetch(() => json(200, { outcome: "SUCCESS", reason: null }));
    await assert.rejects(
      submitCardPayment("abc", CARD),
      (error) => error.kind === "server",
    );
  });
});


describe("QR payment", () => {
  it("encodes the image capability and polls without submitting a payment", async () => {
    assert.equal(qrImageUrl("a/b"), "/api/bank/pay/a%2Fb/qr.png");
    for (const status of ["CREATED", "RESERVED", "FAILED", "EXPIRED", "REVERSED"]) {
      stubFetch(() => json(200, { status, redirectUrl: "http://localhost:5173/return?stan=1" }));
      assert.equal((await fetchQrStatus("qr-id")).status, status);
      assert.equal(calls[0].url, "/api/bank/pay/qr-id/qr/status");
      assert.equal(calls[0].init.method, "GET");
      assert.equal(calls[0].init.body, undefined);
    }
  });
  it("rejects unknown statuses and lost connections", async () => {
    stubFetch(() => json(200, { status: "SUCCESS", redirectUrl: "http://localhost:5173" }));
    await assert.rejects(fetchQrStatus("qr-id"), error => error.kind === "server");
    stubFetch(() => Promise.reject(new TypeError("offline")));
    await assert.rejects(fetchQrStatus("qr-id"), error => error.kind === "network");
  });
});

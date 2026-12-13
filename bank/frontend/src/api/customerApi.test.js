import assert from "node:assert/strict";
import { afterEach, describe, it, mock } from "node:test";
import {
  changeCustomerPassword,
  confirmCustomerMfa,
  CustomerApiError,
  loginCustomer,
  fetchCustomerProfile,
  fetchCustomerAccounts,
  setupCustomerMfa,
  verifyCustomerMfa,
} from "./customerApi.js";

const originalFetch = globalThis.fetch;
const calls = [];

function stubFetch(...responses) {
  calls.length = 0;
  globalThis.fetch = (url, init) => {
    calls.push({ url, init });
    return Promise.resolve(responses.shift() ?? json(200, {}));
  };
}

function json(status, body) {
  return new Response(body === null ? null : JSON.stringify(body), {
    status,
    headers: { "Content-Type": "application/json" },
  });
}

const TOKEN = { token: "customer-token", phase: "PASSWORD_CHANGE", expiresAt: "2030-01-01T00:00:00Z" };

afterEach(() => {
  globalThis.fetch = originalFetch;
  mock.timers.reset();
});

describe("customer authentication API", () => {
  it("logs in without cookies and uses no-store fetch options", async () => {
    stubFetch(json(200, TOKEN));

    assert.deepEqual(await loginCustomer("customer@example.test", "temporary-password"), TOKEN);
    assert.equal(calls[0].url, "/api/customer/auth/login");
    assert.equal(calls[0].init.method, "POST");
    assert.deepEqual(JSON.parse(calls[0].init.body), {
      email: "customer@example.test",
      password: "temporary-password",
    });
    assert.equal(calls[0].init.credentials, "omit");
    assert.equal(calls[0].init.cache, "no-store");
    assert.equal(calls[0].init.referrerPolicy, "no-referrer");
    assert.equal(calls[0].init.headers.Authorization, undefined);
  });

  it("supports password change, MFA setup, confirmation and verification", async () => {
    const setup = { secret: "setup-secret", otpauthUri: "otpauth://totp/Bank:user" };
    const fullToken = { ...TOKEN, phase: "FULL" };
    stubFetch(
      json(200, { ...TOKEN, phase: "MFA_SETUP" }),
      json(200, setup),
      json(200, fullToken),
      json(200, { ...TOKEN, phase: "MFA_PENDING" }),
      json(200, fullToken),
    );

    assert.deepEqual(
      await changeCustomerPassword("password-token", "temporary", "new-password"),
      { ...TOKEN, phase: "MFA_SETUP" },
    );
    assert.deepEqual(await setupCustomerMfa("setup-token"), setup);
    assert.deepEqual(await confirmCustomerMfa("setup-token", "123456"), fullToken);
    assert.deepEqual(await loginCustomer("customer@example.test", "new-password"), {
      ...TOKEN,
      phase: "MFA_PENDING",
    });
    assert.deepEqual(await verifyCustomerMfa("pending-token", "654321"), fullToken);

    assert.deepEqual(JSON.parse(calls[0].init.body), {
      currentPassword: "temporary",
      newPassword: "new-password",
    });
    assert.equal(calls[0].init.headers.Authorization, "Bearer password-token");
    assert.equal(calls[1].url, "/api/customer/auth/mfa/setup");
    assert.equal(calls[1].init.body, undefined);
    assert.equal(calls[2].url, "/api/customer/auth/mfa/confirm");
    assert.deepEqual(JSON.parse(calls[2].init.body), { code: "123456" });
    assert.equal(calls[3].url, "/api/customer/auth/login");
    assert.equal(calls[4].url, "/api/customer/auth/mfa/verify");
  });

  it("rejects malformed token and setup responses", async () => {
    stubFetch(json(200, { token: "missing-phase" }));
    await assert.rejects(loginCustomer("customer@example.test", "password"), (error) =>
      error instanceof CustomerApiError && error.status === 200,
    );

    stubFetch(json(200, { secret: "missing-uri" }));
    await assert.rejects(setupCustomerMfa("setup-token"), (error) =>
      error instanceof CustomerApiError && error.status === 200,
    );
  });
});

describe("customer account overview API", () => {
  const profile = { fullName: "Mila Milic", email: "mila@example.test" };
  const account = { id: "owned-account", accountNumber: "999000000000000001", currency: "RSD",
    balance: 10000.25, availableBalance: 9750.25 };

  it("loads the authenticated profile/accounts using bearer GET without customer IDs, cookies or caching", async () => {
    stubFetch(json(200, profile), json(200, [account]));
    assert.deepEqual(await fetchCustomerProfile("full-token"), profile);
    assert.deepEqual(await fetchCustomerAccounts("full-token"), [account]);
    assert.deepEqual(calls.map(call => call.url), ["/api/customer/me", "/api/customer/accounts"]);
    for (const { init } of calls) {
      assert.equal(init.method, "GET");
      assert.equal(init.headers.Authorization, "Bearer full-token");
      assert.equal(init.body, undefined);
      assert.equal(init.credentials, "omit");
      assert.equal(init.cache, "no-store");
      assert.equal(init.referrerPolicy, "no-referrer");
    }
  });

  it("accepts empty account lists and decimal string balances without client-side money calculations", async () => {
    const decimalAccount = { ...account, balance: "10000.2500", availableBalance: "9750.2500" };
    stubFetch(json(200, []), json(200, [decimalAccount]));
    assert.deepEqual(await fetchCustomerAccounts("token"), []);
    assert.deepEqual(await fetchCustomerAccounts("token"), [decimalAccount]);
  });

  it("rejects malformed profiles and account balances instead of displaying them", async () => {
    for (const body of [{}, { ...profile, fullName: " " }, { ...profile, email: null }]) {
      stubFetch(json(200, body));
      await assert.rejects(fetchCustomerProfile("token"), error => error instanceof CustomerApiError && error.status === 200);
    }
    for (const body of [{}, [null], [{ ...account, balance: -1 }], [{ ...account, availableBalance: null }],
      [{ ...account, balance: "invalid" }], [{ ...account, currency: "unknown" }], [{ ...account, id: null }]]) {
      stubFetch(json(200, body));
      await assert.rejects(fetchCustomerAccounts("token"), error => error instanceof CustomerApiError && error.status === 200);
    }
  });

  it("preserves unauthorized/forbidden statuses so the UI can clear the session", async () => {
    for (const status of [401, 403]) {
      stubFetch(json(status, { message: "Unauthorized" }));
      await assert.rejects(fetchCustomerAccounts("token"), error => error.status === status);
    }
  });

  it("cancels an obsolete dashboard load without turning cancellation into an API error", async () => {
    const controller = new AbortController();
    globalThis.fetch = (_url, init) => new Promise((_resolve, reject) => {
      init.signal.addEventListener("abort", () => reject(new DOMException("Aborted", "AbortError")));
    });
    const pending = fetchCustomerProfile("token", { signal: controller.signal });
    controller.abort();
    await assert.rejects(pending, error => error.name === "AbortError" && !(error instanceof CustomerApiError));
  });
});

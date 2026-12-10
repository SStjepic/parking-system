import assert from "node:assert/strict";
import { afterEach, describe, it, mock } from "node:test";
import {
  changeCustomerPassword,
  confirmCustomerMfa,
  CustomerApiError,
  loginCustomer,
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
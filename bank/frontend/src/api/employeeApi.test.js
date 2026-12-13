import assert from "node:assert/strict";
import { afterEach, describe, it, mock } from "node:test";
import { EmployeeApiError } from "./employeeApi.js";
import {
  changeEmployeePassword,
  confirmEmployeeMfa,
  createEmployee,
  depositToAccount,
  fetchEmployeeProfile,
  issueCard,
  listEmployees,
  listCustomerDirectory,
  loginEmployee,
  openBusinessAccount,
  openPersonalAccount,
  registerMerchant,
  resetEmployeeMfa,
  resetEmployeePassword,
  rotateMerchantKey,
  setEmployeeStatus,
  setupEmployeeMfa,
  verifyEmployeeMfa,
} from "./employeeApi.js";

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

const TOKEN = { token: "token-value", phase: "MFA_SETUP", expiresAt: "2030-01-01T00:00:00Z" };
const PROFILE = { email: "employee@example.test", fullName: "Example Employee", role: "ADMIN", mfaEnabled: true };

afterEach(() => {
  globalThis.fetch = originalFetch;
  mock.timers.reset();
});

describe("employee authentication API", () => {
  it("logs in without cookies and uses no-store fetch options", async () => {
    stubFetch(json(200, TOKEN));

    assert.deepEqual(await loginEmployee("employee@example.test", "password"), TOKEN);
    assert.equal(calls[0].url, "/api/employee/auth/login");
    assert.equal(calls[0].init.method, "POST");
    assert.deepEqual(JSON.parse(calls[0].init.body), {
      email: "employee@example.test",
      password: "password",
    });
    assert.equal(calls[0].init.credentials, "omit");
    assert.equal(calls[0].init.cache, "no-store");
    assert.equal(calls[0].init.referrerPolicy, "no-referrer");
    assert.equal(calls[0].init.headers.Authorization, undefined);
  });

  it("supports password change, MFA setup, confirmation and verification", async () => {
    const fullToken = { ...TOKEN, phase: "FULL" };
    const setup = { secret: "setup-secret", otpauthUri: "otpauth://totp/Bank:user" };
    stubFetch(
      json(200, { ...TOKEN, phase: "MFA_SETUP" }),
      json(200, setup),
      json(200, fullToken),
      json(200, fullToken),
    );

    await changeEmployeePassword("password-token", "temporary", "new-password");
    assert.deepEqual(await setupEmployeeMfa("setup-token"), setup);
    assert.deepEqual(await confirmEmployeeMfa("setup-token", "123456"), fullToken);
    assert.deepEqual(await verifyEmployeeMfa("pending-token", "654321"), fullToken);

    assert.equal(calls[0].url, "/api/employee/auth/password");
    assert.deepEqual(JSON.parse(calls[0].init.body), {
      currentPassword: "temporary",
      newPassword: "new-password",
    });
    assert.equal(calls[0].init.headers.Authorization, "Bearer password-token");
    assert.equal(calls[1].url, "/api/employee/auth/mfa/setup");
    assert.equal(calls[2].url, "/api/employee/auth/mfa/confirm");
    assert.deepEqual(JSON.parse(calls[2].init.body), { code: "123456" });
    assert.equal(calls[3].url, "/api/employee/auth/mfa/verify");
  });

  it("rejects malformed token responses", async () => {
    stubFetch(json(200, { token: "missing-phase" }));
    await assert.rejects(loginEmployee("employee@example.test", "password"), (error) =>
      error instanceof EmployeeApiError && error.status === 200,
    );
  });
});

describe("employee operations API", () => {
  it("loads profile and lists employees with bearer tokens", async () => {
    stubFetch(json(200, PROFILE), json(200, []));

    assert.deepEqual(await fetchEmployeeProfile("full-token"), PROFILE);
    assert.deepEqual(await listEmployees("full-token"), []);
    assert.equal(calls[0].url, "/api/employee/me");
    assert.equal(calls[0].init.headers.Authorization, "Bearer full-token");
    assert.equal(calls[1].url, "/api/admin/employees");
  });

  it("loads a paginated customer directory with encoded filters and no-store", async () => {
    const page = { items: [], page: 1, size: 10, totalElements: 0, totalPages: 0, hasNext: false };
    stubFetch(json(200, page));

    assert.deepEqual(await listCustomerDirectory("employee-token", {
      page: 1,
      size: 10,
      q: "Mila M",
      type: "INDIVIDUAL",
    }), page);
    assert.equal(
      calls[0].url,
      "/api/employee/customers?page=1&size=10&q=Mila+M&type=INDIVIDUAL",
    );
    assert.equal(calls[0].init.headers.Authorization, "Bearer employee-token");
    assert.equal(calls[0].init.cache, "no-store");
  });

  it("posts account deposits with step-up and idempotency headers without caching", async () => {
    const response = { depositId: "deposit-id", balanceAfter: "125.0000" };
    stubFetch(json(201, response));

    assert.deepEqual(await depositToAccount("employee-token", "account/id", {
      amount: "25.00",
      currency: "RSD",
      description: "Cash deposit",
    }, { idempotencyKey: "request-id", stepUpCode: "123456" }), response);
    assert.equal(calls[0].url, "/api/employee/accounts/account%2Fid/deposits");
    assert.equal(calls[0].init.method, "POST");
    assert.equal(calls[0].init.headers.Authorization, "Bearer employee-token");
    assert.equal(calls[0].init.headers["X-Step-Up-Code"], "123456");
    assert.equal(calls[0].init.headers["Idempotency-Key"], "request-id");
    assert.deepEqual(JSON.parse(calls[0].init.body), {
      amount: "25.00",
      currency: "RSD",
      description: "Cash deposit",
    });
    assert.equal(calls[0].init.cache, "no-store");
    assert.equal(calls[0].init.credentials, "omit");
  });

  it("sends step-up codes for employee administration", async () => {
    const employeeId = "a0f7a33f-f2d9-4e16-a3cd-e4e773438899";
    const employee = {
      firstName: "Ana",
      lastName: "Test",
      jmbg: "0201990123450",
      dateOfBirth: "1990-01-02",
      nationality: "Serbian",
      country: "Serbia",
      city: "Novi Sad",
      street: "Main Street",
      streetNumber: "12A",
      postalCode: "21000",
      email: "a@bank.test",
      phoneNumber: "+381641234567",
      identificationDocumentType: "IDENTITY_CARD",
      identificationDocumentNumber: "AB123456",
      identificationDocumentExpiryDate: "2099-01-02",
    };
    stubFetch(
      json(201, { employee: { id: employeeId }, temporaryPassword: "temporary" }),
      json(204, null),
      json(204, null),
      json(200, { temporaryPassword: "reset" }),
      json(204, null),
    );

    await createEmployee("admin-token", "111111", employee);
    await setEmployeeStatus("admin-token", employeeId, false, "222222");
    await setEmployeeStatus("admin-token", employeeId, true, "333333");
    await resetEmployeePassword("admin-token", employeeId, "444444");
    await resetEmployeeMfa("admin-token", employeeId, "555555");

    assert.equal(calls[0].url, "/api/admin/employees");
    assert.equal(calls[0].init.headers["X-Step-Up-Code"], "111111");
    assert.deepEqual(JSON.parse(calls[0].init.body), employee);
    assert.equal(calls[1].url, `/api/admin/employees/${employeeId}/deactivate`);
    assert.equal(calls[2].url, `/api/admin/employees/${employeeId}/activate`);
    assert.equal(calls[3].url, `/api/admin/employees/${employeeId}/password-reset`);
    assert.equal(calls[4].url, `/api/admin/employees/${employeeId}/mfa-reset`);
    assert.ok(calls.every(({ init }) => init.headers.Authorization === "Bearer admin-token"));
  });

  it("submits personal/business onboarding and one-time card issuance", async () => {
    const personal = { firstName: "Mila", lastName: "Milic", jmbg: "0201990123450" };
    const business = { businessName: "Parking", taxId: "123456788", email: "parking@example.test" };
    const requestId = "a0f7a33f-f2d9-4e16-a3cd-e4e773438899";
    stubFetch(json(201, { account: { id: "account-id" } }), json(201, {}), json(201, {}));

    await openPersonalAccount("employee-token", personal);
    await openBusinessAccount("employee-token", business);
    await issueCard("employee-token", "account/id", "VISA", requestId);

    assert.equal(calls[0].url, "/api/employee/customers");
    assert.deepEqual(JSON.parse(calls[0].init.body), personal);
    assert.equal(calls[1].url, "/api/employee/businesses");
    assert.deepEqual(JSON.parse(calls[1].init.body), business);
    assert.equal(calls[2].url, "/api/employee/accounts/account%2Fid/cards");
    assert.equal(calls[2].init.headers["Idempotency-Key"], requestId);
    assert.deepEqual(JSON.parse(calls[2].init.body), { brand: "VISA" });
  });

  it("registers and rotates PSP credentials with step-up", async () => {
    stubFetch(json(201, { merchantId: "MRC-1", hmacKey: "one-time" }), json(200, {}));

    await registerMerchant("admin-token", "123456", {
      pspTaxId: "123456788",
      callbackUrl: "https://psp.example.test/callback",
    });
    await rotateMerchantKey("admin-token", "654321", "MRC-1");

    assert.equal(calls[0].url, "/api/admin/merchants");
    assert.equal(calls[0].init.headers["X-Step-Up-Code"], "123456");
    assert.equal(calls[1].url, "/api/admin/merchants/MRC-1/key-rotation");
    assert.equal(calls[1].init.headers["X-Step-Up-Code"], "654321");
  });

  it("preserves validation errors without echoing request data", async () => {
    stubFetch(json(400, { message: "Validation failed", errors: { email: "invalid" } }));

    await assert.rejects(createEmployee("admin-token", "123456", { email: "bad" }), (error) => {
      assert.ok(error instanceof EmployeeApiError);
      assert.equal(error.status, 400);
      assert.equal(error.message, "Validation failed");
      assert.deepEqual(error.fieldErrors, { email: "invalid" });
      assert.equal(JSON.stringify(error).includes("bad"), false);
      return true;
    });
  });
});
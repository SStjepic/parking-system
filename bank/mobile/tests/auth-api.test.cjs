const { test } = require('node:test');
const assert = require('node:assert/strict');
const { createBankApiServices } = require('../.test-build/services/api.js');
const now = Date.parse('2026-12-10T12:00:00Z');
const expiresAt = '2026-12-10T12:30:00Z';
const json = data => new Response(JSON.stringify(data), { status: 200 });
const profile = { fullName: 'Customer Person', email: 'customer@example.com' };

test('password login returns the real phase and never creates a full session', async () => {
  for (const phase of ['PASSWORD_CHANGE', 'MFA_SETUP', 'MFA_PENDING']) {
    let request;
    const { authService } = createBankApiServices('https://bank.test/api', async (url, init) => {
      request = { url, init }; return json({ token: 'phase-token', phase, expiresAt });
    }, () => now);
    const challenge = await authService.signIn(' customer@example.com ', 'password');
    assert.equal(challenge.phase, phase);
    assert.equal(challenge.accessToken, undefined);
    assert.equal(request.url, 'https://bank.test/api/customer/auth/login');
    assert.equal(request.init.headers.Authorization, undefined);
    assert.deepEqual(JSON.parse(request.init.body), { email: 'customer@example.com', password: 'password' });
  }
});

test('initial setup phases cannot enroll or verify from native', async () => {
  let calls = 0;
  const { authService } = createBankApiServices('https://bank.test/api', async () => { calls++; return json({}); }, () => now);
  for (const phase of ['PASSWORD_CHANGE', 'MFA_SETUP']) {
    await assert.rejects(authService.verifyMfa({ token: 'phase-token', phase, expiresAt }, '123456'), { code: 'INVALID_STEP' });
  }
  assert.equal(calls, 0);
});

test('TOTP verification exchanges phase token for full token and checks the real profile', async () => {
  const calls = [];
  const { authService } = createBankApiServices('https://bank.test/api', async (url, init) => {
    calls.push({ url, init });
    return url.endsWith('/verify') ? json({ token: 'full-token', phase: 'FULL', expiresAt }) : json(profile);
  }, () => now);
  const session = await authService.verifyMfa({ token: 'phase-token', phase: 'MFA_PENDING', expiresAt }, '123456');
  assert.equal(calls[0].init.headers.Authorization, 'Bearer phase-token');
  assert.deepEqual(JSON.parse(calls[0].init.body), { code: '123456' });
  assert.equal(calls[1].url, 'https://bank.test/api/customer/me');
  assert.equal(calls[1].init.headers.Authorization, 'Bearer full-token');
  assert.deepEqual(session, { accessToken: 'full-token', expiresAt, customer: { name: profile.fullName, email: profile.email } });
});

test('expired phase and expired stored session are rejected before any network request', async () => {
  let calls = 0;
  const { authService } = createBankApiServices('https://bank.test/api', async () => { calls++; return json({}); }, () => now);
  const expired = '2026-12-10T11:59:59Z';
  await assert.rejects(authService.verifyMfa({ token: 'phase', phase: 'MFA_PENDING', expiresAt: expired }, '123456'), { code: 'CHALLENGE_EXPIRED' });
  await assert.rejects(authService.restoreSession({ accessToken: 'full', expiresAt: expired }), { code: 'UNAUTHORIZED' });
  assert.equal(calls, 0);
});

test('restoring stored metadata verifies its token at the bank', async () => {
  let calls = 0;
  const { authService } = createBankApiServices('https://bank.test/api', async () => { calls++; return json(profile); }, () => now);
  const stored = { accessToken: 'full-token', expiresAt };
  const session = await authService.restoreSession(stored);
  assert.equal(calls, 1);
  assert.equal(session.customer.name, profile.fullName);
});

test('home reads existing profile/accounts and selects the same first RSD account as the backend', async () => {
  const paths = [];
  const { accountsService } = createBankApiServices('https://bank.test/api', async url => {
    paths.push(url);
    return url.endsWith('/me') ? json(profile) : json([
      { accountNumber: '100', currency: 'EUR', balance: 1, availableBalance: 1 },
      { accountNumber: '300', currency: 'RSD', balance: 30, availableBalance: 20 },
      { accountNumber: '200', currency: 'RSD', balance: 200.25, availableBalance: 150.25 },
    ]);
  });
  assert.deepEqual(await accountsService.getHome('full'), { customerName: 'Customer Person', accountNumber: '200',
    currency: 'RSD', balance: '200.25', availableBalance: '150.25' });
  assert.equal(paths.length, 2);
  assert.ok(paths.every(url => !url.includes('/bank/mobile')));
});

test('bank rejects stale full sessions centrally but invalid MFA stays a phase error', async () => {
  let invalidated = 0;
  const { authService, accountsService } = createBankApiServices('https://bank.test/api',
    async () => new Response('{}', { status: 401 }), () => now, () => invalidated++);
  await assert.rejects(authService.verifyMfa({ token: 'phase', phase: 'MFA_PENDING', expiresAt }, '123456'), { code: 'UNAUTHORIZED' });
  assert.equal(invalidated, 0);
  await assert.rejects(accountsService.getHome('full'), { code: 'UNAUTHORIZED' });
  assert.ok(invalidated > 0);
});

test('missing API configuration cannot fall back to local payment/authentication data', async () => {
  let calls = 0;
  const { authService } = createBankApiServices('', async () => { calls++; return json({}); });
  await assert.rejects(authService.signIn('a', 'b'), { code: 'CONFIGURATION' });
  assert.equal(calls, 0);
});

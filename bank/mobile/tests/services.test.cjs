const { test } = require('node:test');
const assert = require('node:assert/strict');
const { createMockServices } = require('../.test-build/services/mock.js');

function fixture() {
  let time = Date.parse('2026-12-01T12:00:00Z');
  return { ...createMockServices(() => time), advance: (ms) => { time += ms; } };
}

async function login(auth, username = 'ana@example.com') {
  const challenge = await auth.signIn(username, 'demo-password');
  return challenge.nextStep === 'MFA_SETUP'
    ? auth.confirmMfaEnrollment(challenge.challengeId, '123456')
    : auth.verifyMfa(challenge.challengeId, '123456');
}

test('password step issues no session; wrong credentials and unverified tokens are rejected', async () => {
  const { authService: auth } = fixture();
  await assert.rejects(auth.signIn('ana@example.com', 'wrong'), { code: 'INVALID_CREDENTIALS' });
  const challenge = await auth.signIn('ana@example.com', 'demo-password');
  assert.equal(challenge.nextStep, 'MFA_VERIFY');
  assert.equal(challenge.accessToken, undefined);
  await assert.rejects(auth.restoreSession(challenge.challengeId), { code: 'UNAUTHORIZED' });
});

test('MFA rejects incorrect codes, consumes a challenge once and revokes logged out sessions', async () => {
  const { authService: auth } = fixture();
  const challenge = await auth.signIn('ana@example.com', 'demo-password');
  await assert.rejects(auth.verifyMfa(challenge.challengeId, '000000'), { code: 'INVALID_CODE' });
  const session = await auth.verifyMfa(challenge.challengeId, '123456');
  assert.equal((await auth.restoreSession(session.accessToken)).customer.id, 'ana');
  await assert.rejects(auth.verifyMfa(challenge.challengeId, '123456'), { code: 'CHALLENGE_EXPIRED' });
  await auth.signOut(session.accessToken);
  await assert.rejects(auth.restoreSession(session.accessToken), { code: 'UNAUTHORIZED' });
});

test('enrollment must be completed before a new customer receives a session', async () => {
  const { authService: auth } = fixture();
  const challenge = await auth.signIn('marko@example.com', 'demo-password');
  assert.equal(challenge.nextStep, 'MFA_SETUP');
  await assert.rejects(auth.verifyMfa(challenge.challengeId, '123456'), { code: 'INVALID_STEP' });
  const session = await auth.confirmMfaEnrollment(challenge.challengeId, '123456');
  assert.equal(session.customer.id, 'marko');
  assert.equal((await auth.signIn('marko@example.com', 'demo-password')).nextStep, 'MFA_VERIFY');
});

test('MFA challenge expires and is invalidated after five failed attempts', async () => {
  const f = fixture();
  const challenge = await f.authService.signIn('ana@example.com', 'demo-password');
  f.advance(5 * 60_000);
  await assert.rejects(f.authService.verifyMfa(challenge.challengeId, '123456'), { code: 'CHALLENGE_EXPIRED' });
  const fresh = await f.authService.signIn('ana@example.com', 'demo-password');
  for (let i = 0; i < 5; i++) {
    await assert.rejects(f.authService.verifyMfa(fresh.challengeId, '000000'), { code: 'INVALID_CODE' });
  }
  await assert.rejects(f.authService.verifyMfa(fresh.challengeId, '123456'), { code: 'CHALLENGE_EXPIRED' });
});

test('payments require a session and recognized demo payload; payer comes from the session', async () => {
  const { authService: auth, paymentsService: payments } = fixture();
  await assert.rejects(payments.previewQrPayment('invalid', 'SEP-DEMO:SUCCESS'), { code: 'UNAUTHORIZED' });
  const session = await login(auth);
  await assert.rejects(payments.previewQrPayment(session.accessToken, 'https://example.com'), { code: 'INVALID_QR' });
  const preview = await payments.previewQrPayment(session.accessToken, 'SEP-DEMO:SUCCESS');
  assert.equal(preview.payerAccount, session.customer.accountNumber);
  assert.equal(preview.amount, '100.00');
});

test('concurrent confirmations and new keys for one preview return the same payment', async () => {
  const { authService: auth, paymentsService: payments } = fixture();
  const { accessToken: token } = await login(auth);
  const first = await payments.previewQrPayment(token, 'SEP-DEMO:SUCCESS');
  const [a, b] = await Promise.all([
    payments.confirmPayment(token, first.previewId, 'one'),
    payments.confirmPayment(token, first.previewId, 'one'),
  ]);
  assert.equal(a.paymentId, b.paymentId);
  assert.equal(a.status, 'SUCCESS');
  assert.equal((await payments.confirmPayment(token, first.previewId, 'two')).paymentId, a.paymentId);
  const second = await payments.previewQrPayment(token, 'SEP-DEMO:SUCCESS');
  await assert.rejects(payments.confirmPayment(token, second.previewId, 'one'), { code: 'CONFLICT' });
  await assert.rejects(payments.confirmPayment(token, second.previewId, 'two'), { code: 'CONFLICT' });
});

test('one customer cannot confirm or inspect another customer payment', async () => {
  const { authService: auth, paymentsService: payments } = fixture();
  const ana = await login(auth);
  const marko = await login(auth, 'marko@example.com');
  const preview = await payments.previewQrPayment(ana.accessToken, 'SEP-DEMO:SUCCESS');
  await assert.rejects(payments.confirmPayment(marko.accessToken, preview.previewId, 'other'), { code: 'NOT_FOUND' });
  const payment = await payments.confirmPayment(ana.accessToken, preview.previewId, 'mine');
  await assert.rejects(payments.getPaymentStatus(marko.accessToken, payment.paymentId), { code: 'NOT_FOUND' });
});

test('failed payments stay failed and delayed confirmations require a status check', async () => {
  const f = fixture();
  const { authService: auth, paymentsService: payments } = f;
  const { accessToken: token } = await login(auth);
  const failedPreview = await payments.previewQrPayment(token, 'SEP-DEMO:FAILED');
  const failed = await payments.confirmPayment(token, failedPreview.previewId, 'failed');
  assert.equal(failed.status, 'FAILED');
  assert.equal((await payments.getPaymentStatus(token, failed.paymentId)).status, 'FAILED');
  const preview = await payments.previewQrPayment(token, 'SEP-DEMO:PENDING');
  const payment = await payments.confirmPayment(token, preview.previewId, 'pending');
  assert.equal(payment.status, 'PENDING');
  assert.equal((await payments.getPaymentStatus(token, payment.paymentId)).status, 'PENDING');
  f.advance(5_000);
  assert.equal((await payments.getPaymentStatus(token, payment.paymentId)).status, 'SUCCESS');
  assert.equal((await payments.getPaymentStatus(token, payment.paymentId)).status, 'SUCCESS');
});

test('expired previews cannot be paid and expired sessions cannot access payments', async () => {
  const f = fixture();
  const { accessToken: token } = await login(f.authService);
  const preview = await f.paymentsService.previewQrPayment(token, 'SEP-DEMO:SUCCESS');
  f.advance(5 * 60_000);
  await assert.rejects(f.paymentsService.confirmPayment(token, preview.previewId, 'late'), { code: 'EXPIRED' });
  f.advance(10 * 60_000);
  await assert.rejects(f.authService.restoreSession(token), { code: 'UNAUTHORIZED' });
  await assert.rejects(f.paymentsService.previewQrPayment(token, 'SEP-DEMO:SUCCESS'), { code: 'UNAUTHORIZED' });
});

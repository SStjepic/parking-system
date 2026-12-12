const { test, mock } = require('node:test');
const assert = require('node:assert/strict');
const { validateIpsQr } = require('../.test-build/payments/ips.js');
const { createBankApiServices } = require('../.test-build/services/api.js');
const valid = 'K:PR|V:01|C:1|R:840000000095584510|N:Parking Service|I:RSD100,00|SF:221|S:Parking payment|RO:001';
const preview = { previewId: 'bank-id', recipientName: 'Parking', recipientAccount: '840000000095584510',
  amount: '100.00', currency: 'RSD', purpose: 'Parking payment', reference: '001',
  payerAccount: '840000000095584510', expiresAt: '2026-12-07T12:10:00Z' };
const json = (data, status = 200) => new Response(JSON.stringify(data), { status });

test('IPS validator accepts NBS examples, multiline names and model 97', () => {
  assert.equal(validateIpsQr(valid).I, 'RSD100,00');
  for (const reference of ['9714123412', '9754567812F48K012', '0014-1234-12']) {
    assert.equal(validateIpsQr(valid.replace(/RO:[^|]+/, `RO:${reference}`)).RO, reference);
  }
  assert.equal(validateIpsQr(valid.replace('N:Parking Service', 'N:Čigra\nNovi Sad')).N, 'Čigra\nNovi Sad');
  for (const amount of ['100,', '100,1', '0,01']) validateIpsQr(valid.replace('100,00', amount));
});

test('IPS validator rejects malformed structure, checksum, decimals and duplicate fields', () => {
  const invalid = [' ' + valid, valid + '|', valid + '|K:PR', valid + '|UNKNOWN:x',
    valid.replace('K:PR', 'K:EK'), valid.replace('840000000095584510', '840000000095584511'),
    valid.replace('RSD100,00', 'EUR100,00'), valid.replace('100,00', '0,00'),
    valid.replace('100,00', '100.00'), valid.replace('100,00', '1000000000000,'), valid.replace('100,00', '100,001'),
    valid.replace(/RO:[^|]+/, 'RO:9714123413'), valid + '|RL:ABC',
    valid.replace('SF:221', 'SF:999'), valid.replace('N:Parking Service', 'N:🅿')];
  for (const payload of invalid) assert.throws(() => validateIpsQr(payload), { code: 'INVALID_QR' });
});

test('API preview validates locally and sends bearer token without a caller-supplied customer', async () => {
  const calls = [];
  const api = createBankApiServices('https://bank.test/api/', async (url, init) => {
    calls.push({ url, init }); return json(preview);
  });
  await assert.rejects(api.paymentsService.previewQrPayment('token', 'invalid'), { code: 'INVALID_QR' });
  assert.equal(calls.length, 0);
  assert.deepEqual(await api.paymentsService.previewQrPayment('token', valid), preview);
  assert.equal(calls[0].url, 'https://bank.test/api/customer/ips/preview');
  assert.equal(calls[0].init.headers.Authorization, 'Bearer token');
  assert.deepEqual(JSON.parse(calls[0].init.body), { payload: valid });
});

test('confirmation keeps request ID and status lookup only reads the existing payment', async () => {
  const calls = [];
  const api = createBankApiServices('https://bank.test/api', async (url, init) => {
    calls.push({ url, init }); return json({ ...preview, paymentId: 'bank-id', status: 'SUCCESS' });
  });
  await api.paymentsService.confirmPayment('token', 'bank-id', 'stable-request');
  await api.paymentsService.getPaymentStatus('token', 'bank-id');
  assert.deepEqual(JSON.parse(calls[0].init.body), { requestId: 'stable-request' });
  assert.equal(calls[0].url, 'https://bank.test/api/customer/ips/bank-id/confirm');
  assert.equal(calls[1].init.method, 'GET');
  assert.equal(calls[1].init.body, undefined);
});

test('API handles auth, conflict, expiry, unavailable bank and invalid responses safely', async () => {
  for (const [status, code] of [[401, 'UNAUTHORIZED'], [403, 'FORBIDDEN'], [404, 'NOT_FOUND'],
    [409, 'CONFLICT'], [410, 'EXPIRED'], [500, 'SERVER_ERROR']]) {
    const api = createBankApiServices('https://bank.test/api', async () => json({ message: 'internal secret' }, status));
    await assert.rejects(api.accountsService.getHome('token'), error => error.code === code && !error.message.includes('secret'));
  }
  const malformed = createBankApiServices('https://bank.test/api', async () => json({}));
  await assert.rejects(malformed.accountsService.getHome('token'), { code: 'SERVER_ERROR' });
  const unavailable = createBankApiServices('https://bank.test/api', async () => { throw new TypeError('offline'); });
  await assert.rejects(unavailable.paymentsService.confirmPayment('token', 'bank-id', 'stable'), { code: 'NETWORK' });
});

test('a timed out confirmation remains uncertain and is never automatically submitted again', async () => {
  mock.timers.enable({ apis: ['setTimeout'] });
  try {
    let attempts = 0;
    const api = createBankApiServices('https://bank.test/api', async (_url, init) => {
      attempts++;
      return new Promise((_resolve, reject) => init.signal.addEventListener('abort', () => reject(new Error('timeout'))));
    });
    const pending = api.paymentsService.confirmPayment('token', 'bank-id', 'stable');
    mock.timers.tick(15_000);
    await assert.rejects(pending, { code: 'NETWORK' });
    assert.equal(attempts, 1);
  } finally { mock.timers.reset(); }
});

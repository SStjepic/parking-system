import test from 'node:test';
import assert from 'node:assert/strict';
import { qrResult } from './qrPaymentState.js';

test('only a reserved QR payment is displayed as successful', () => {
  assert.equal(qrResult('CREATED', '/return'), null);
  assert.equal(qrResult('RESERVED', '/return').outcome, 'SUCCESS');
  for (const status of ['FAILED', 'EXPIRED', 'REVERSED']) {
    assert.equal(qrResult(status, '/return').outcome, 'FAILED');
  }
});

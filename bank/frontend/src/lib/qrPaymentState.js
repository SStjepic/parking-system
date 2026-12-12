export function qrResult(status, redirectUrl) {
  if (status === 'CREATED') return null;
  return { outcome: status === 'RESERVED' ? 'SUCCESS' : 'FAILED', reason: null, redirectUrl };
}

const PAYMENT_PATH = /^\/pay\/([A-Za-z0-9_-]{1,64})\/?$/;

export function parsePaymentId(pathname) {
  if (typeof pathname !== "string") {
    return null;
  }
  const match = PAYMENT_PATH.exec(pathname);
  return match ? match[1] : null;
}

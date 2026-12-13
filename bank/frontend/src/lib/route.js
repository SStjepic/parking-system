const PAYMENT_PATH = /^\/pay\/([A-Za-z0-9_-]{1,64})\/?$/;
const EMPLOYEE_PATH = /^\/employee\/?$/;
const CUSTOMER_PATH = /^\/customer\/?$/;

export function parsePaymentId(pathname) {
  if (typeof pathname !== "string") {
    return null;
  }
  const match = PAYMENT_PATH.exec(pathname);
  return match ? match[1] : null;
}

export function isEmployeePortalPath(pathname) {
  return typeof pathname === "string" && EMPLOYEE_PATH.test(pathname);
}

export function isCustomerPortalPath(pathname) {
  return typeof pathname === "string" && CUSTOMER_PATH.test(pathname);
}

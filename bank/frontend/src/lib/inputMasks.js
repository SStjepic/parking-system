export function formatPan(raw) {
  const digits = String(raw ?? "")
    .replace(/\D/g, "")
    .slice(0, 16);
  return digits.replace(/(\d{4})(?=\d)/g, "$1 ");
}

export function formatExpiry(raw) {
  const text = String(raw ?? "");
  const longYear = /^\s*(\d{1,2})\s*[/.-]\s*\d{2}(\d{2})\s*$/.exec(text);
  const digits = longYear
    ? longYear[1].padStart(2, "0") + longYear[2]
    : text.replace(/\D/g, "").slice(0, 4);
  if (digits.length === 1 && digits >= "2") {
    return `0${digits}`;
  }
  if (digits.length > 2) {
    return `${digits.slice(0, 2)}/${digits.slice(2)}`;
  }
  return digits;
}

export function formatSecurityCode(raw) {
  return String(raw ?? "")
    .replace(/\D/g, "")
    .slice(0, 3);
}

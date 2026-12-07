import { detectBrand } from "./brands.js";
import { isValidLuhn } from "./luhn.js";

export const FIELD_ORDER = ["pan", "expiry", "securityCode", "cardHolderName"];

const PAN_LENGTH = 16;
const MAX_YEARS_AHEAD = 10;
const EXPIRY = /^(0[1-9]|1[0-2])\/(\d{2})$/;
const HOLDER = /^[A-Z][A-Z .'-]{1,25}$/;

export function normalizeHolderName(name) {
  return String(name ?? "")
    .replace(/Đ/g, "DJ")
    .replace(/đ/g, "DJ")
    .normalize("NFD")
    .replace(/\p{M}+/gu, "")
    .toUpperCase()
    .replace(/\s+/g, " ")
    .trim();
}

function validatePan(raw) {
  const value = String(raw ?? "").replace(/[ -]/g, "");
  if (value === "") return "required";
  if (!/^\d+$/.test(value) || value.length !== PAN_LENGTH) return "panLength";
  if (detectBrand(value) === null) return "panBrand";
  if (!isValidLuhn(value)) return "panLuhn";
  return null;
}

function validateExpiry(raw, now) {
  const value = String(raw ?? "").trim();
  if (value === "") return "required";
  const match = EXPIRY.exec(value);
  if (!match) return "expiryFormat";
  const expiry = (2000 + Number(match[2])) * 12 + Number(match[1]);
  const current = now.getUTCFullYear() * 12 + now.getUTCMonth() + 1;
  if (expiry < current) return "expiryPast";
  if (expiry > current + MAX_YEARS_AHEAD * 12) return "expiryFuture";
  return null;
}

function validateSecurityCode(raw) {
  const value = String(raw ?? "");
  if (value === "") return "required";
  return /^\d{3}$/.test(value) ? null : "codeFormat";
}

function validateHolderName(raw) {
  if (String(raw ?? "").trim() === "") return "required";
  return HOLDER.test(normalizeHolderName(raw)) ? null : "nameFormat";
}

export function validateCard(card, now = new Date()) {
  const checks = {
    pan: validatePan(card.pan),
    expiry: validateExpiry(card.expiry, now),
    securityCode: validateSecurityCode(card.securityCode),
    cardHolderName: validateHolderName(card.cardHolderName),
  };
  return Object.fromEntries(
    Object.entries(checks).filter(([, code]) => code !== null),
  );
}

export function toPaymentRequest(card) {
  return {
    pan: String(card.pan ?? "").replace(/\D/g, ""),
    expiry: String(card.expiry ?? "").trim(),
    securityCode: String(card.securityCode ?? ""),
    cardHolderName: String(card.cardHolderName ?? "")
      .replace(/\s+/g, " ")
      .trim(),
  };
}

const DAY_LABELS = {
  MONDAY: "Mon",
  TUESDAY: "Tue",
  WEDNESDAY: "Wed",
  THURSDAY: "Thu",
  FRIDAY: "Fri",
  SATURDAY: "Sat",
  SUNDAY: "Sun",
};
const DAY_ORDER = Object.keys(DAY_LABELS);

// The amount stays a string: format() takes it as an exact decimal, never a float. Its decimals are shown
// as sent, because sr-RS would otherwise round RSD to whole dinars and hide part of the charged price.
export function formatMoney({ amount, currency }) {
  const digits = amount.split(".")[1]?.length ?? 0;
  return new Intl.NumberFormat("sr-RS", {
    style: "currency",
    currency,
    minimumFractionDigits: digits,
    maximumFractionDigits: digits,
  }).format(amount);
}

// Zone and tariff times are already Belgrade wall-clock rules (ADR 0012), so they are shown as-is.
export function formatTime(localTime) {
  return localTime.slice(0, 5);
}

export function formatDays(days) {
  if (days.length === 7) return "Every day";
  const indexes = days.map((day) => DAY_ORDER.indexOf(day));
  const contiguous = indexes.every((index, i) => i === 0 || index === indexes[i - 1] + 1);
  if (contiguous && days.length >= 3) return `${DAY_LABELS[days[0]]}–${DAY_LABELS[days.at(-1)]}`;
  return days.map((day) => DAY_LABELS[day]).join(", ");
}

export function formatHours(minMinutes, maxMinutes) {
  const min = minMinutes / 60;
  const max = maxMinutes / 60;
  return min === max ? `${min} h` : `${min}–${max} h`;
}

const INSTANT_FORMAT = new Intl.DateTimeFormat("sr-RS", {
  timeZone: "Europe/Belgrade",
  dateStyle: "short",
  timeStyle: "short",
});

// Instants from the API are UTC; users see Belgrade time (ADR 0012).
export function formatInstant(iso) {
  return INSTANT_FORMAT.format(new Date(iso));
}

// Users see outcomes, not internal states.
const SESSION_STATUS_LABELS = {
  ACTIVE: "Active",
  EXPIRED: "Ended",
  CANCELLED: "Not started",
  PENDING_PAYMENT: "Awaiting payment",
};
const ORDER_STATUS_LABELS = {
  CREATED: "Processing",
  PENDING_PAYMENT: "Processing",
  PAID: "Paid",
  FAILED: "Failed",
  CANCELLED: "Not completed",
  REFUND_PENDING: "Refund pending",
  REFUNDED: "Refunded",
};
const ORDER_TYPE_LABELS = { INITIAL: "Parking", EXTENSION: "Extension" };

export const sessionStatusLabel = (status) => SESSION_STATUS_LABELS[status] ?? status;
export const orderStatusLabel = (status) => ORDER_STATUS_LABELS[status] ?? status;
export const orderTypeLabel = (type) => ORDER_TYPE_LABELS[type] ?? type;

export function formatCountdown(ms) {
  const totalSeconds = Math.ceil(ms / 1000);
  const hours = Math.floor(totalSeconds / 3600);
  const minutes = Math.floor((totalSeconds % 3600) / 60);
  const seconds = totalSeconds % 60;
  return `${hours}:${String(minutes).padStart(2, "0")}:${String(seconds).padStart(2, "0")}`;
}

export function shortenDisplayValue(value, maxLength = 32) {
  if (typeof value !== "string" || maxLength < 3 || value.length <= maxLength) {
    return value;
  }
  const sideLength = Math.floor((maxLength - 1) / 2);
  return `${value.slice(0, sideLength)}…${value.slice(-sideLength)}`;
}
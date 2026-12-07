export function detectBrand(pan) {
  const digits = String(pan ?? "").replace(/\D/g, "");
  if (digits.startsWith("4")) {
    return "VISA";
  }
  if (digits.length >= 2) {
    const firstTwo = Number(digits.slice(0, 2));
    if (firstTwo >= 51 && firstTwo <= 55) {
      return "MASTERCARD";
    }
  }
  if (digits.length >= 4) {
    const firstFour = Number(digits.slice(0, 4));
    if (firstFour >= 2221 && firstFour <= 2720) {
      return "MASTERCARD";
    }
    if (firstFour === 9891) {
      return "DINACARD";
    }
  }
  return null;
}

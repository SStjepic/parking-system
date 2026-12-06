export function formatMoney(amount, currency) {
  return `${amount} ${currency}`;
}

export function trimRate(rate) {
  return rate.includes(".") ? rate.replace(/\.?0+$/, "") : rate;
}

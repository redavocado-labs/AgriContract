/**
 * "1.700.000.000,00 ₫": the contract's `money` (digits, a dot, two decimals)
 * grouped the Vietnamese way as text, never through a float. Always two
 * decimals after a comma, as the web app shows money (SRS IV.2.1, D148); a
 * longer fraction is kept as sent, never rounded.
 */
export function vnd(amount: string): string {
  const [whole, fraction = ''] = amount.split('.');
  const grouped = whole.replace(/\B(?=(\d{3})+(?!\d))/g, '.');
  return `${grouped},${fraction.padEnd(2, '0')} ₫`;
}

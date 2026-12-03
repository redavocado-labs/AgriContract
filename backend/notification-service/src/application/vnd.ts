/**
 * "1.700.000.000 ₫": the contract's `money` (digits, a dot, two decimals)
 * grouped the Vietnamese way as text, never through a float. Đồng has no
 * minor unit in practice, so ".00" is dropped; other cents stay, after a
 * comma ("1.500,50 ₫").
 */
export function vnd(amount: string): string {
  const [whole, cents = '00'] = amount.split('.');
  const grouped = whole.replace(/\B(?=(\d{3})+(?!\d))/g, '.');
  return /^0*$/.test(cents) ? `${grouped} ₫` : `${grouped},${cents} ₫`;
}

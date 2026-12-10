/*
 * Words shared by the Vietnamese mail texts (D146), in the terms of the
 * contract template 2.0 and the terms of use: Bên mua / Bên bán.
 */

/** A party as a mail sentence names it, lower case: "bên mua", "bên bán". */
export const PARTY_VI = { BUYER: 'bên mua', SELLER: 'bên bán' } as const;

/** The first letter upper case, for a party at the start of a sentence. */
export function capitalize(text: string): string {
  return text.charAt(0).toUpperCase() + text.slice(1);
}

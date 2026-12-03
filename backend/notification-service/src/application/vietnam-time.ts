/*
 * Instants in Vietnam time for email bodies (D146): every party of a contract
 * reads the time in Asia/Ho_Chi_Minh, written dd/MM/yyyy HH:mm:ss.
 */

const VIETNAM_TIME = new Intl.DateTimeFormat('en-GB', {
  timeZone: 'Asia/Ho_Chi_Minh',
  year: 'numeric',
  month: '2-digit',
  day: '2-digit',
  hour: '2-digit',
  minute: '2-digit',
  second: '2-digit',
  hourCycle: 'h23',
});

/** "04/11/2026 17:15:00" in Asia/Ho_Chi_Minh. */
export function vietnamTime(instant: Date): string {
  const part = Object.fromEntries(
    VIETNAM_TIME.formatToParts(instant).map((p) => [p.type, p.value]),
  );
  return `${part.day}/${part.month}/${part.year} ${part.hour}:${part.minute}:${part.second}`;
}

/** "04/11/2026" in Asia/Ho_Chi_Minh, for a date without a time of day. */
export function vietnamDate(instant: Date): string {
  return vietnamTime(instant).slice(0, 10);
}

/** "04/11/2026 17:15:00 (giờ Việt Nam)": an instant as a mail line shows it. */
export function vietnamInstant(instant: Date): string {
  return `${vietnamTime(instant)} (giờ Việt Nam)`;
}

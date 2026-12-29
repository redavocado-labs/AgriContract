const APP_PATH =
  /^\/(workspace|contracts|seller|operations|inspections|disputes|admin|account|notifications)(\/|$)/

/** Pages that use `AppShell` (side menu) rather than the public header. */
export function isAppPath(pathname: string): boolean {
  return APP_PATH.test(pathname)
}

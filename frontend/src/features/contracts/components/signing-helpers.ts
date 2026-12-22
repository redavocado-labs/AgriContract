import { useAuthStore } from "@/shared/auth/auth-store"
import { keycloak } from "@/shared/auth/keycloak"

/** signatureAuthMaxAgeSeconds (signature design §4): the signature must come within this long of the step-up login. */
export const SIGN_WINDOW_SECONDS = 300
/** "Ký hợp đồng" always asks for the password again, unless the user has just come back from that login. */
export const JUST_LOGGED_IN_SECONDS = 30
/** "Gửi lại mã" reuses the login while at least this long is left to type the new code. */
export const RESEND_MIN_LEFT_SECONDS = 120
const SAFETY_MS = 5_000

/** Seconds since the last real login, on the server clock; null when the token carries no auth_time. */
export function authAgeSeconds(): number | null {
  const { authTime } = useAuthStore.getState()
  if (!authTime || !Number.isFinite(authTime)) return null
  return Date.now() / 1000 - (keycloak.timeSkew ?? 0) - authTime
}

/** When the server stops accepting this login for the signature, in local ms. */
export function loginDeadlineMs(): number | null {
  const { authTime } = useAuthStore.getState()
  if (!authTime || !Number.isFinite(authTime)) return null
  return (
    (authTime + SIGN_WINDOW_SECONDS + (keycloak.timeSkew ?? 0)) * 1000 -
    SAFETY_MS
  )
}

export function maskEmail(email: string | null | undefined) {
  if (!email) return null
  const [name, domain] = email.split("@")
  if (!name || !domain) return null
  return `${name.slice(0, 1)}***@${domain}`
}

export const OTHER_PARTY = { BUYER: "bên bán", SELLER: "bên mua" } as const

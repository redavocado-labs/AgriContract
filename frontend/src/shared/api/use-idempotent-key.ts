import { useRef } from "react"
import { newIdempotencyKey } from "./client"

/**
 * Rule D-03: creates one Idempotency-Key per user submission intent, reuses it
 * across retries for the same input fingerprint, and renews it after success or
 * when the input fingerprint changes.
 */
export function useIdempotentKey(fingerprint: string) {
  const stateRef = useRef<{ fingerprint: string; key: string } | null>(null)

  function getKey(): string {
    if (!stateRef.current || stateRef.current.fingerprint !== fingerprint) {
      stateRef.current = { fingerprint, key: newIdempotencyKey() }
    }
    return stateRef.current.key
  }

  function reset() {
    stateRef.current = null
  }

  return { getKey, reset }
}

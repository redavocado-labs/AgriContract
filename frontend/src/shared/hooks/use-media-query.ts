import { useSyncExternalStore } from "react"

/**
 * Whether a CSS media query matches, kept in sync with the viewport. For layouts that must render only one of two
 * variants (a map or a form twice would duplicate ids and state), not just hide one with CSS. False where
 * matchMedia does not exist (tests, server).
 */
export function useMediaQuery(query: string) {
  return useSyncExternalStore(
    (notify) => {
      if (typeof window === "undefined" || !window.matchMedia) return () => {}
      const list = window.matchMedia(query)
      list.addEventListener("change", notify)
      return () => list.removeEventListener("change", notify)
    },
    () => typeof window !== "undefined" && !!window.matchMedia && window.matchMedia(query).matches,
    () => false
  )
}

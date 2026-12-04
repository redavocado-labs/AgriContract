/**
 * True in dev/test when MSW planned handlers are active (VITE_MOCK_API=planned or bf04).
 * Always false in production builds and when VITE_MOCK_API is empty.
 */
export function isPlannedMockActive(): boolean {
  if (!import.meta.env.DEV) return false
  const mode = import.meta.env.VITE_MOCK_API
  return mode === "planned" || mode === "bf04"
}

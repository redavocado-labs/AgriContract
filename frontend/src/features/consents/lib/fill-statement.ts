/**
 * The server's sentence with its [X] placeholders replaced by the figures shown to the user. Null when a placeholder
 * has no value: the user must never tick a sentence with a hole in it.
 */
export function fillStatement(
  text: string,
  values: Record<string, string> = {}
): string | null {
  let missing = false
  const filled = text.replace(/\[([^\]]+)\]/g, (_, name: string) => {
    if (values[name] === undefined) missing = true
    return values[name] ?? ""
  })
  return missing ? null : filled
}

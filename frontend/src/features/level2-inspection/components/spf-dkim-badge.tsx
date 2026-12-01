import { StatusBadge } from "@/shared/ui/status-badge"
import type { SpfDkimResult } from "../api/level2-intake"
import { SPF_DKIM_BADGE } from "../lib/level2-status"

export function SpfDkimBadge({ result }: { result: SpfDkimResult }) {
  const meta = SPF_DKIM_BADGE[result]
  return <StatusBadge variant={meta.variant}>SPF/DKIM: {meta.label}</StatusBadge>
}

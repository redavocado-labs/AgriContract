import { vietnamDateTimeShort } from "@/shared/lib/vietnam-time"
import type { Contract } from "../types/contract"

interface SignatureSlotsProps {
  contract: Contract
  /** The viewer's side of the contract. */
  role: "BUYER" | "SELLER" | null
  /** The viewer has signed. */
  signed: boolean
}

/** The two signature boxes, buyer then seller; the viewer's own box is highlighted. */
export function SignatureSlots({ contract, role, signed }: SignatureSlotsProps) {
  const slots: Array<{
    role: "BUYER" | "SELLER"
    label: string
    id: string
    name?: string
    signedAt?: string
  }> = [
    {
      role: "BUYER",
      label: "Bên mua",
      id: contract.buyerId,
      name: contract.buyerName,
      signedAt: contract.signedBy?.find((item) => item.role === "BUYER")?.signedAt,
    },
    {
      role: "SELLER",
      label: "Bên bán",
      id: contract.sellerId,
      name: contract.sellerName,
      signedAt: contract.signedBy?.find((item) => item.role === "SELLER")?.signedAt,
    },
  ]

  return (
    <div className="grid gap-3 sm:grid-cols-2">
      {slots.map((slot) => {
        const mine = slot.role === role
        // signedBy is undefined while the server does not send it: then the other party's state is unknown.
        const known = contract.signedBy !== undefined || mine
        const slotSigned = Boolean(slot.signedAt) || (mine && signed)
        return (
          <div
            key={slot.role}
            className={
              mine
                ? "rounded-md border-2 border-primary/40 bg-primary-tint/40 p-4"
                : "rounded-md border border-border p-4"
            }
          >
            <div className="flex items-center justify-between gap-2">
              <span className="text-caption font-semibold text-text-secondary">
                {mine ? `${slot.label} (bạn)` : slot.label}
              </span>
              {slotSigned ? (
                <span className="inline-flex items-center gap-1 text-caption font-semibold text-success">
                  <span className="ms text-base" aria-hidden="true">
                    check_circle
                  </span>
                  Đã ký
                </span>
              ) : known ? (
                <span className="inline-flex items-center gap-1 text-caption text-text-muted">
                  <span className="ms text-base" aria-hidden="true">
                    hourglass_top
                  </span>
                  Chưa ký
                </span>
              ) : (
                <span className="text-caption text-text-muted">Chưa rõ</span>
              )}
            </div>
            <div className="mt-1 truncate text-meta font-semibold text-text-primary">
              {slot.name ?? `Tổ chức ${slot.id.slice(0, 8)}`}
            </div>
            <div className="mt-4 flex h-10 items-end border-b border-dashed border-border">
              {slotSigned ? (
                <span className="text-caption text-text-primary">
                  {slot.signedAt ? vietnamDateTimeShort(slot.signedAt) : "Đã ký"}
                </span>
              ) : (
                <span className="text-caption text-text-muted">
                  {mine ? "Chữ ký của bạn" : known ? "Chờ chữ ký" : "Chưa có thông tin chữ ký"}
                </span>
              )}
            </div>
          </div>
        )
      })}
    </div>
  )
}

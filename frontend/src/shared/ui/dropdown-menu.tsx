import type { ReactNode } from "react"
import { Menu as MenuPrimitive } from "@base-ui/react/menu"

import { cn } from "@/shared/lib/utils"

interface DropdownMenuItem {
  key: string
  label: ReactNode
  icon?: string
  danger?: boolean
  onSelect?: () => void
}

interface DropdownMenuProps {
  /** aria-label cho nút trigger — luôn bắt buộc. */
  triggerLabel: string
  /** Material Symbols ligature name. Mặc định "more_horiz". */
  triggerIcon?: string
  /** Optional visible text label; renders a text + chevron button instead of icon-only. */
  triggerText?: ReactNode
  items: DropdownMenuItem[]
}

/**
 * Dùng cho hành động phụ trên hàng bảng (brief §6.5) hoặc menu tài khoản. Tự vẽ
 * nút trigger vì Menu.Trigger tự render ra <button>.
 */
function DropdownMenu({
  triggerLabel,
  triggerIcon = "more_horiz",
  triggerText,
  items,
}: DropdownMenuProps) {
  return (
    <MenuPrimitive.Root>
      <MenuPrimitive.Trigger
        aria-label={triggerLabel}
        className={cn(
          "inline-flex items-center justify-center rounded-md border border-border bg-surface text-text-primary transition-colors hover:bg-surface-muted",
          triggerText ? "min-h-11 gap-2 px-3 text-meta font-medium" : "size-11 text-text-secondary"
        )}
      >
        {triggerText ? (
          <>
            <span className="max-w-52 truncate">{triggerText}</span>
            <span className="ms text-base text-text-secondary">expand_more</span>
          </>
        ) : (
          <span className="ms text-lg">{triggerIcon}</span>
        )}
      </MenuPrimitive.Trigger>
      <MenuPrimitive.Portal>
        <MenuPrimitive.Positioner sideOffset={6} align="end" className="z-50">
          <MenuPrimitive.Popup className="min-w-48 overflow-hidden rounded-md border border-border bg-surface py-1 shadow-lg">
            {items.map((item) => (
              <MenuPrimitive.Item
                key={item.key}
                onClick={item.onSelect}
                className={cn(
                  "flex cursor-pointer items-center gap-2.5 px-3 py-2 text-meta data-[highlighted]:bg-surface-muted",
                  item.danger ? "text-danger" : "text-text-primary"
                )}
              >
                {item.icon ? <span className="ms text-base">{item.icon}</span> : null}
                {item.label}
              </MenuPrimitive.Item>
            ))}
          </MenuPrimitive.Popup>
        </MenuPrimitive.Positioner>
      </MenuPrimitive.Portal>
    </MenuPrimitive.Root>
  )
}

export { DropdownMenu }
export type { DropdownMenuItem }

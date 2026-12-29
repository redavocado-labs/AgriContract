import type { ReactNode } from "react"
import { Menu as MenuPrimitive } from "@base-ui/react/menu"

import { POPUP_MOTION } from "@/shared/lib/motion"
import { cn } from "@/shared/lib/utils"

interface DropdownMenuItem {
  key: string
  label: ReactNode
  icon?: string
  badge?: number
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
  /** Hiển thị chấm đỏ báo có thông báo mới ở góc trên phải của nút trigger. */
  hasUnreadDot?: boolean
  /** Số thông báo chưa đọc hiển thị dạng huy hiệu đỏ ở góc trên phải của nút trigger. */
  unreadBadge?: number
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
  hasUnreadDot = false,
  unreadBadge,
  items,
}: DropdownMenuProps) {
  return (
    <MenuPrimitive.Root>
      <MenuPrimitive.Trigger
        aria-label={triggerText ? undefined : triggerLabel}
        className={cn(
          "group/menu relative inline-flex items-center justify-center rounded-md border border-border bg-surface text-text-primary transition-colors hover:bg-surface-muted",
          triggerText ? "min-h-11 gap-2 px-3 text-meta font-medium" : "size-11 text-text-secondary"
        )}
      >
        {triggerText ? (
          <>
            <span className="max-w-52 truncate">{triggerText}</span>
            <span className="ms text-base text-text-secondary transition-transform duration-200 group-data-[popup-open]/menu:rotate-180" aria-hidden="true">
              expand_more
            </span>
          </>
        ) : (
          <span className="ms text-lg" aria-hidden="true">
            {triggerIcon}
          </span>
        )}
        {unreadBadge !== undefined && unreadBadge > 0 ? (
          <span
            aria-hidden="true"
            className="absolute -top-2 -right-2 inline-flex h-5 min-w-5 items-center justify-center rounded-full bg-danger px-1.5 text-micro leading-none font-bold text-primary-foreground ring-2 ring-surface"
          >
            {unreadBadge > 99 ? "99+" : unreadBadge}
          </span>
        ) : hasUnreadDot ? (
          <span
            aria-hidden="true"
            className="absolute -top-1.5 -right-1.5 size-3.5 rounded-full bg-danger ring-2 ring-surface"
          />
        ) : null}
      </MenuPrimitive.Trigger>
      <MenuPrimitive.Portal>
        <MenuPrimitive.Positioner sideOffset={6} align="end" className="z-50">
          <MenuPrimitive.Popup className={cn("min-w-48 overflow-hidden rounded-md border border-border bg-surface py-1 shadow-lg", POPUP_MOTION)}>
            {items.map((item) => (
              <MenuPrimitive.Item
                key={item.key}
                onClick={item.onSelect}
                className={cn(
                  "flex cursor-pointer items-center gap-2.5 px-3 py-2 text-meta data-[highlighted]:bg-surface-muted",
                  item.danger ? "text-danger" : "text-text-primary"
                )}
              >
                {item.icon ? (
                  <span className="ms text-base" aria-hidden="true">
                    {item.icon}
                  </span>
                ) : null}
                <span className="flex-1">{item.label}</span>
                {item.badge !== undefined && item.badge > 0 ? (
                  <span className="ml-2 inline-flex min-w-5 items-center justify-center rounded-full bg-danger px-1.5 py-0.5 text-micro font-bold text-primary-foreground">
                    {item.badge > 99 ? "99+" : item.badge}
                  </span>
                ) : null}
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

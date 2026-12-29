import type { ReactNode } from "react"
import { Dialog } from "@base-ui/react/dialog"

import { cn } from "@/shared/lib/utils"

type ModalSize = "sm" | "md" | "lg"

const sizeClassName: Record<ModalSize, string> = {
  sm: "w-[calc(100vw-2rem)] max-w-md",
  md: "w-[calc(100vw-2rem)] max-w-xl",
  lg: "w-[calc(100vw-2rem)] max-w-2xl",
}

interface ModalProps {
  open: boolean
  onOpenChange: (open: boolean) => void
  size?: ModalSize
  title: ReactNode
  titleClassName?: string
  children: ReactNode
  footer?: ReactNode
}

function Modal({
  open,
  onOpenChange,
  size = "md",
  title,
  titleClassName,
  children,
  footer,
}: ModalProps) {
  return (
    <Dialog.Root open={open} onOpenChange={onOpenChange}>
      <Dialog.Portal>
        <Dialog.Backdrop className="fixed inset-0 z-50 bg-black/40 transition-opacity duration-200 data-[ending-style]:opacity-0 data-[starting-style]:opacity-0" />
        <Dialog.Popup
          className={cn(
            "fixed top-1/2 left-1/2 z-50 flex max-h-[calc(100dvh-2rem)] -translate-x-1/2 -translate-y-1/2 flex-col overflow-hidden rounded-md border-[0.5px] border-border bg-surface",
            "transition-[opacity,scale] duration-200 ease-out data-[ending-style]:scale-95 data-[ending-style]:opacity-0 data-[starting-style]:scale-95 data-[starting-style]:opacity-0",
            sizeClassName[size]
          )}
        >
          <div className="shrink-0 border-b-[0.5px] border-border px-5 py-4">
            <Dialog.Title className={cn("text-base font-medium text-text-primary", titleClassName)}>
              {title}
            </Dialog.Title>
          </div>
          <div className="min-h-0 flex-1 overflow-y-auto p-5 text-sm text-text-secondary">{children}</div>
          {footer ? (
            <div className="flex shrink-0 justify-end gap-2 border-t-[0.5px] border-border px-5 py-4">
              {footer}
            </div>
          ) : null}
        </Dialog.Popup>
      </Dialog.Portal>
    </Dialog.Root>
  )
}

export { Modal }
export type { ModalSize }

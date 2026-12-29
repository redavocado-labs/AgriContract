import type { ReactNode } from "react"
import { Dialog } from "@base-ui/react/dialog"

import { cn } from "@/shared/lib/utils"

interface BottomSheetProps {
  open: boolean
  onOpenChange: (open: boolean) => void
  title?: ReactNode
  description?: ReactNode
  children: ReactNode
  className?: string
}

/** Neo đáy, có thanh kéo trên phone (brief Mobile §9); từ 640px là hộp giữa màn, rộng tối đa 576px. */
function BottomSheet({ open, onOpenChange, title, description, children, className }: BottomSheetProps) {
  return (
    <Dialog.Root open={open} onOpenChange={onOpenChange}>
      <Dialog.Portal>
        <Dialog.Backdrop className="fixed inset-0 bg-black/45 transition-opacity duration-200 data-[ending-style]:opacity-0 data-[starting-style]:opacity-0" />
        <Dialog.Popup
          className={cn(
            "fixed inset-x-0 bottom-0 max-h-[90dvh] overflow-y-auto rounded-t-[22px] bg-surface px-5 pt-2.5 pb-6",
            "sm:bottom-1/2 sm:mx-auto sm:max-w-xl sm:translate-y-1/2 sm:rounded-lg sm:pt-5",
            "transition-transform duration-200 data-[ending-style]:translate-y-full data-[starting-style]:translate-y-full",
            "sm:data-[ending-style]:translate-y-1/2 sm:data-[starting-style]:translate-y-1/2",
            className
          )}
        >
          <div className="mx-auto mb-4 h-1 w-9 rounded-full bg-border sm:hidden" />
          {title ? (
            <Dialog.Title className="mb-1.5 text-h2 font-medium text-text-primary">{title}</Dialog.Title>
          ) : null}
          {description ? (
            <Dialog.Description className="mb-4.5 text-sm leading-relaxed text-text-secondary">
              {description}
            </Dialog.Description>
          ) : null}
          {children}
        </Dialog.Popup>
      </Dialog.Portal>
    </Dialog.Root>
  )
}

export { BottomSheet }

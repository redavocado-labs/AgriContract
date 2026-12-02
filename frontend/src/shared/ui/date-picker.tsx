import { useRef, type ComponentProps, type ReactNode } from "react"

import { cn } from "@/shared/lib/utils"

interface DatePickerProps extends Omit<ComponentProps<"input">, "id" | "type"> {
  id?: string
  label?: ReactNode
  required?: boolean
  error?: string
  containerClassName?: string
}

/**
 * Native <input type="date"> with a custom calendar button that invokes
 * HTMLInputElement.showPicker() (hiding the inconsistent native indicator).
 */
function DatePicker({
  id,
  label,
  required,
  error,
  containerClassName,
  className,
  ref,
  disabled,
  ...props
}: DatePickerProps) {
  const innerRef = useRef<HTMLInputElement | null>(null)

  function setRefs(node: HTMLInputElement | null) {
    innerRef.current = node
    if (typeof ref === "function") {
      ref(node)
    } else if (ref) {
      ref.current = node
    }
  }

  function openPicker() {
    const input = innerRef.current
    if (!input || disabled) return
    input.focus()
    try {
      input.showPicker?.()
    } catch {
      /* Fallback: focus is enough when showPicker is unsupported. */
    }
  }

  return (
    <div className={cn("flex flex-col", containerClassName)}>
      {label ? (
        <label htmlFor={id} className="mb-1.5 text-caption text-text-primary">
          {label} {required ? <span className="text-danger">*</span> : null}
        </label>
      ) : null}
      <div
        className={cn(
          "flex items-center justify-between rounded-sm border-[0.5px] bg-surface px-3 py-2.5 focus-within:ring-2",
          error
            ? "border-danger focus-within:ring-danger/20"
            : "border-border focus-within:border-primary focus-within:ring-primary/20"
        )}
      >
        <input
          ref={setRefs}
          id={id}
          type="date"
          disabled={disabled}
          className={cn(
            "w-full bg-transparent text-sm text-text-primary outline-none [&::-webkit-calendar-picker-indicator]:hidden",
            className
          )}
          {...props}
        />
        <button
          type="button"
          tabIndex={-1}
          disabled={disabled}
          aria-label="Mở lịch chọn ngày"
          onClick={openPicker}
          className="inline-flex shrink-0 cursor-pointer items-center justify-center pl-2 text-text-muted hover:text-text-primary disabled:cursor-not-allowed disabled:opacity-50"
        >
          <span className="ms text-lg" aria-hidden="true">
            calendar_today
          </span>
        </button>
      </div>
      {error ? <div className="mt-1 text-caption text-danger">{error}</div> : null}
    </div>
  )
}

export { DatePicker }

import { useEffect, useId, useRef, useState, type KeyboardEvent } from "react"
import { useQuery } from "@tanstack/react-query"
import { cn } from "@/shared/lib/utils"
import {
  MIN_SUGGESTION_QUERY_LENGTH,
  suggestListings,
  type ListingSuggestion,
} from "../api/saved-listings"

const KIND_LABELS: Record<ListingSuggestion["kind"], string> = {
  PRODUCT: "Sản phẩm",
  REGION: "Vùng trồng",
  SELLER: "Bên bán",
}

interface ListingSearchComboboxProps {
  value: string
  onChange: (value: string) => void
  onSelectSuggestion: (suggestion: ListingSuggestion) => void
  placeholder?: string
  className?: string
}

export function ListingSearchCombobox({
  value,
  onChange,
  onSelectSuggestion,
  placeholder = "Tìm theo tên nguồn hàng hoặc vùng trồng...",
  className,
}: ListingSearchComboboxProps) {
  const listboxId = useId()
  const containerRef = useRef<HTMLDivElement>(null)
  const [debouncedQ, setDebouncedQ] = useState(value.trim())
  const [open, setOpen] = useState(false)
  const [activeIndex, setActiveIndex] = useState(-1)

  useEffect(() => {
    const trimmed = value.trim()
    const timer = setTimeout(() => {
      setDebouncedQ(trimmed)
    }, 250)
    return () => clearTimeout(timer)
  }, [value])

  const query = useQuery({
    queryKey: ["listings", "suggestions", debouncedQ],
    queryFn: ({ signal }) => suggestListings(debouncedQ, signal),
    enabled: debouncedQ.length >= MIN_SUGGESTION_QUERY_LENGTH,
    retry: false,
    staleTime: 30_000,
  })

  const suggestions = query.isError ? [] : (query.data ?? [])
  const showList =
    open &&
    debouncedQ.length >= MIN_SUGGESTION_QUERY_LENGTH &&
    suggestions.length > 0

  useEffect(() => {
    setActiveIndex(-1)
  }, [debouncedQ, suggestions.length])

  useEffect(() => {
    function handleOutside(event: MouseEvent) {
      if (
        containerRef.current &&
        !containerRef.current.contains(event.target as Node)
      ) {
        setOpen(false)
      }
    }
    document.addEventListener("mousedown", handleOutside)
    return () => document.removeEventListener("mousedown", handleOutside)
  }, [])

  function pick(suggestion: ListingSuggestion) {
    onSelectSuggestion(suggestion)
    setOpen(false)
    setActiveIndex(-1)
  }

  function handleKeyDown(event: KeyboardEvent<HTMLInputElement>) {
    if (!showList) return
    if (event.key === "ArrowDown") {
      event.preventDefault()
      setActiveIndex((prev) =>
        prev < suggestions.length - 1 ? prev + 1 : 0
      )
    } else if (event.key === "ArrowUp") {
      event.preventDefault()
      setActiveIndex((prev) =>
        prev > 0 ? prev - 1 : suggestions.length - 1
      )
    } else if (event.key === "Enter" && activeIndex >= 0) {
      const chosen = suggestions[activeIndex]
      if (chosen) {
        event.preventDefault()
        pick(chosen)
      }
    } else if (event.key === "Escape") {
      setOpen(false)
      setActiveIndex(-1)
    }
  }

  const activeOptionId =
    showList && activeIndex >= 0 ? `${listboxId}-opt-${activeIndex}` : undefined

  return (
    <div ref={containerRef} className={cn("relative", className)}>
      <div className="relative flex items-center">
        <span
          aria-hidden="true"
          className="ms pointer-events-none absolute left-3 text-lg text-text-muted"
        >
          search
        </span>
        <input
          type="search"
          role="combobox"
          aria-autocomplete="list"
          aria-expanded={showList}
          aria-controls={showList ? listboxId : undefined}
          aria-activedescendant={activeOptionId}
          aria-label="Tìm kiếm nguồn hàng"
          value={value}
          placeholder={placeholder}
          onFocus={() => setOpen(true)}
          onChange={(event) => {
            onChange(event.target.value)
            setOpen(true)
          }}
          onKeyDown={handleKeyDown}
          className="h-11 w-full rounded-md border border-border bg-surface pr-3 pl-10 text-body-sm text-text-primary outline-none placeholder:text-text-muted focus:border-primary focus:ring-2 focus:ring-primary/20"
        />
      </div>

      {showList ? (
        <ul
          id={listboxId}
          role="listbox"
          aria-label="Gợi ý tìm kiếm"
          className="absolute right-0 left-0 z-30 mt-1 max-h-72 overflow-y-auto rounded-md border border-border bg-surface py-1 shadow-md"
        >
          {suggestions.map((item, index) => {
            const active = index === activeIndex
            return (
              <li
                key={`${item.kind}-${item.text}`}
                id={`${listboxId}-opt-${index}`}
                role="option"
                aria-selected={active}
                onMouseDown={(event) => {
                  event.preventDefault()
                  pick(item)
                }}
                onMouseEnter={() => setActiveIndex(index)}
                className={cn(
                  "flex min-h-11 cursor-pointer items-center justify-between gap-3 px-3.5 py-2 text-body-sm",
                  active
                    ? "bg-primary-tint text-primary"
                    : "text-text-primary hover:bg-surface-muted"
                )}
              >
                <span className="truncate font-medium">{item.text}</span>
                <span className="shrink-0 text-caption text-text-secondary">
                  {KIND_LABELS[item.kind]}
                </span>
              </li>
            )
          })}
        </ul>
      ) : null}
    </div>
  )
}

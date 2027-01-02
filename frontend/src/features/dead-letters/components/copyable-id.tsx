import { useState } from "react"
import { Button } from "@/shared/ui/button"
import { useToast } from "@/shared/ui/toast"

interface CopyableIdProps {
  value: string
  fieldName: string
}

export function CopyableId({ value, fieldName }: CopyableIdProps) {
  const toast = useToast()
  const [copied, setCopied] = useState(false)

  async function handleCopy() {
    try {
      if (navigator.clipboard?.writeText) {
        await navigator.clipboard.writeText(value)
      }
      setCopied(true)
      toast.add({ title: `Đã chép ${fieldName}`, type: "success" })
      window.setTimeout(() => setCopied(false), 2000)
    } catch {
      toast.add({
        title: `Không thể chép ${fieldName}`,
        type: "danger",
      })
    }
  }

  return (
    <div className="flex flex-col items-start gap-2 sm:flex-row sm:items-center sm:justify-end">
      <span className="break-all font-mono text-caption text-text-primary">
        {value}
      </span>
      <Button
        type="button"
        variant="outline"
        aria-label={copied ? `Đã chép ${fieldName}` : `Chép ${fieldName}`}
        onClick={() => void handleCopy()}
        className="w-full shrink-0 sm:w-auto"
      >
        <span className="ms text-base" aria-hidden="true">
          content_copy
        </span>
        <span>{copied ? "Đã chép" : "Chép"}</span>
      </Button>
    </div>
  )
}

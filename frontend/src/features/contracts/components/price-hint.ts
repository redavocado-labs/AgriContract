import { useWatch, type Control } from "react-hook-form"

import { formatDecimalVnd } from "@/shared/lib/decimal-display"
import type { OfferValues } from "../schemas/offer"

function priceHint(value: string | undefined): string | undefined {
  const raw = String(value ?? "").trim()
  return /^\d+(\.\d+)?$/.test(raw) ? `${formatDecimalVnd(raw)} ₫/kg` : undefined
}

/** The price fields hold plain decimals ("95000.00"); this reads them back in Vietnamese format (C-03). */
export function usePriceHints(control: Control<OfferValues>) {
  const [agreed, minimum, maximum] = useWatch({
    control,
    name: ["agreedPrice", "minimumUnitPrice", "maximumUnitPrice"],
  })
  return {
    agreed: priceHint(agreed),
    minimum: priceHint(minimum),
    maximum: priceHint(maximum),
  }
}

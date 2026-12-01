import { useQuery } from "@tanstack/react-query"

import { getPriceItems, getPriceQuote } from "../api/public-catalog"
import type { PriceStripItem } from "../components/price-strip"

const HIGHLANDS_PROVINCES = [
  { slug: "dak-lak", label: "Đắk Lắk" },
  { slug: "lam-dong", label: "Lâm Đồng" },
  { slug: "gia-lai", label: "Gia Lai" },
  { slug: "dak-nong", label: "Đắk Nông" },
] as const

async function fetchRegionalCoffeePrices(
  signal?: AbortSignal
): Promise<PriceStripItem[]> {
  const settled = await Promise.allSettled(
    HIGHLANDS_PROVINCES.map(async ({ slug }) => {
      const items = await getPriceItems(slug, signal)
      const sortedItems = [...items].sort((a, b) =>
        a.itemName.localeCompare(b.itemName, "vi")
      )
      const first = sortedItems[0]
      if (!first) return null
      const quote = await getPriceQuote(slug, first.itemSlug, signal)
      return {
        id: `${quote.provinceSlug}-${quote.itemSlug}`,
        label: `${quote.province} · ${quote.itemName}`,
        priceVnd: quote.price,
        unit: "₫/kg",
        numericPrice: Number(quote.price),
      }
    })
  )

  return settled
    .flatMap((result) =>
      result.status === "fulfilled" && result.value !== null
        ? [result.value]
        : []
    )
    .sort((a, b) => b.numericPrice - a.numericPrice)
    .map(({ id, label, priceVnd, unit }) => ({ id, label, priceVnd, unit }))
}

export function useRegionalCoffeePrices() {
  return useQuery({
    queryKey: ["public-regional-coffee-prices"],
    queryFn: ({ signal }) => fetchRegionalCoffeePrices(signal),
    retry: false,
    staleTime: 5 * 60_000,
  })
}

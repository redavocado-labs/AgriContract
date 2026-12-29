import { FactGrid } from "@/shared/ui/fact-grid"
import { useState } from "react"
import { useFieldArray, useForm } from "react-hook-form"
import { zodResolver } from "@hookform/resolvers/zod"
import { useQuery, useQueryClient } from "@tanstack/react-query"
import { Link, useNavigate } from "react-router-dom"
import {
  canReserveListing,
  getListing,
  type Listing,
} from "@/features/listings"
import { applyServerFieldErrors, parseApiError } from "@/shared/api/errors"
import { useRecoverableWrite } from "@/shared/api/operation-recovery"
import { useAuthStore } from "@/shared/auth/auth-store"
import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { EmptyState } from "@/shared/ui/empty-state"
import { MoneyDisplay } from "@/shared/ui/money-display"
import { SkeletonCard, SkeletonPanel } from "@/shared/ui/skeleton"
import { capabilities } from "../api/capabilities"
import { createContract, listContracts } from "../api/contracts"
import {
  OFFER_SERVER_FIELD_MESSAGES,
  OFFER_SERVER_FIELDS,
  offerDefaults,
  offerSchema,
  offerTerms,
  type OfferOutput,
  type OfferValues,
} from "../schemas/offer"
import { contractError } from "../types/presentation"
import { ContractFailure } from "./contract-state"
import { CreateContractFinancialSection } from "./create-contract-financial-section"
import { CreateContractPricingSchedule } from "./create-contract-pricing-schedule"
import { CreateContractSummarySidebar } from "./create-contract-summary-sidebar"
import { formatOfferKg } from "./listing-picker"

export { ListingPicker } from "./listing-picker"

export function OfferForm({
  listingId,
  allowed,
  onChangeListing,
}: {
  listingId: string
  allowed: boolean
  onChangeListing: () => void
}) {
  const viewerId = useAuthStore((state) => state.userId)
  const listing = useQuery({
    queryKey: ["listing", viewerId, listingId],
    queryFn: ({ signal }) => getListing(listingId, signal),
    enabled: !!viewerId,
    retry: false,
  })
  if (listing.isPending)
    return (
      <div role="status" aria-label="Đang tải nguồn hàng" className="space-y-3">
        <SkeletonCard className="h-32" />
        <SkeletonPanel className="h-64" />
      </div>
    )
  if (listing.isError)
    return (
      <ContractFailure
        error={listing.error}
        retry={() => void listing.refetch()}
      />
    )
  if (listing.data.sellerId === viewerId || !canReserveListing(listing.data))
    return (
      <EmptyState
        title="Nguồn hàng này hiện chưa nhận đề nghị hợp đồng"
        description="Nguồn hàng phải đang mở bán, còn đủ khối lượng tối thiểu và thuộc một bên bán khác."
        actionLabel="Chọn nguồn hàng khác"
        onAction={onChangeListing}
      />
    )
  return (
    <OfferEditor
      listing={listing.data}
      allowed={allowed}
      onChangeListing={onChangeListing}
      reloadListing={() => void listing.refetch()}
    />
  )
}

function OfferEditor({
  listing,
  allowed,
  onChangeListing,
  reloadListing,
}: {
  listing: Listing
  allowed: boolean
  onChangeListing: () => void
  reloadListing: () => void
}) {
  const userId = useAuthStore((state) => state.userId)
  const navigate = useNavigate()
  const cache = useQueryClient()
  const [error, setError] = useState("")
  const [stale, setStale] = useState(false)
  const operation = useRecoverableWrite("create-offer", listing.listingId)
  const {
    register,
    control,
    watch,
    setError: setFormError,
    handleSubmit,
    formState: { errors, isSubmitting },
  } = useForm<OfferValues, unknown, OfferOutput>({
    resolver: zodResolver(offerSchema),
    defaultValues: offerDefaults(listing),
  })
  const milestones = useFieldArray({ control, name: "milestones" })
  const total = (watch("milestones") ?? []).reduce(
    (sum, m) => sum + (Number(m.committedQuantity) || 0),
    0
  )
  const busy = isSubmitting || operation.busy
  const submit = handleSubmit(async (values) => {
    if (!userId || !allowed) return
    setError("")
    const request = {
      listingId: listing.listingId,
      listingVersionToken: listing.listingVersionToken,
      terms: offerTerms(values),
      ...(capabilities.offerValidity.enabled
        ? { offerValidityBusinessDays: values.offerValidityBusinessDays }
        : {}),
    }
    let contract
    try {
      contract = await operation.run({
        binding: JSON.stringify(request),
        reconcile: async () => {
          // The list can be reviewed, but its rows cannot be attributed to this command.
          await cache.fetchQuery({
            queryKey: ["contracts", userId, "BUYER", "", 0],
            queryFn: ({ signal }) =>
              listContracts(userId, "BUYER", "", 0, signal),
            retry: false,
            staleTime: 0,
          })
          return "replay"
        },
        send: (key) => createContract(request, key, userId),
      })
    } catch (failure) {
      const { code } = parseApiError(failure)
      applyServerFieldErrors(
        failure,
        setFormError,
        OFFER_SERVER_FIELDS,
        OFFER_SERVER_FIELD_MESSAGES
      )
      setError(contractError(failure))
      if (
        code === "LISTING_VERSION_MISMATCH" ||
        code === "INSUFFICIENT_LISTING_QUANTITY"
      )
        setStale(true)
      return
    }
    if (useAuthStore.getState().userId !== userId) return
    cache.setQueryData(["contract", userId, contract.id], contract)
    void cache
      .invalidateQueries({ queryKey: ["contracts", userId] })
      .catch(() => {})
    navigate(`/contracts/${encodeURIComponent(contract.id)}`)
  })
  return (
    <form
      onSubmit={submit}
      noValidate
      className="grid gap-5 lg:grid-cols-[minmax(0,1fr)_320px]"
    >
      <div className="min-w-0 space-y-5">
        <section className="space-y-3 rounded-md border border-border bg-surface p-4 sm:p-5">
          <div className="flex flex-wrap items-center justify-between gap-3">
            <h2 className="text-h2 font-bold text-text-primary">
              {listing.productName ?? "Nguồn hàng cà phê"}
            </h2>
            <Button type="button" variant="outline" onClick={onChangeListing}>
              Đổi nguồn hàng
            </Button>
          </div>
          <FactGrid
            variant="plain"
            items={[
              {
                label: "Đơn giá chào bán",
                value: (
                  <MoneyDisplay
                    emphasis="inherit"
                    amount={listing.askingUnitPrice}
                    unit="₫/kg"
                  />
                ),
              },
              { label: "Khả dụng", value: formatOfferKg(listing.quantityAvailable) },
              {
                label: "Đặt tối thiểu",
                value: formatOfferKg(listing.minOrderQuantity),
              },
              {
                label: "Vùng trồng",
                value: listing.regionText ?? "Chưa có thông tin",
              },
            ]}
          />
          {stale && (
            <Banner
              variant="warning"
              actionLabel="Tải lại nguồn hàng"
              onAction={() => {
                setStale(false)
                reloadListing()
              }}
            >
              Nguồn hàng vừa thay đổi hoặc không đủ số lượng. Tải lại rồi kiểm
              tra khối lượng các đợt trước khi gửi lại.
            </Banner>
          )}
          {operation.pending && !operation.busy && (
            <Banner variant="warning" role="status">
              Chưa xác nhận được kết quả của đề nghị trước.{" "}
              <Link to="/contracts" className="underline">
                Xem danh sách hợp đồng
              </Link>{" "}
              để kiểm tra trước khi gửi lại.
            </Banner>
          )}
        </section>

        <fieldset disabled={!allowed || busy} className="space-y-5">
          <CreateContractPricingSchedule
            register={register}
            control={control}
            errors={errors}
            milestones={milestones.fields}
            appendMilestone={milestones.append}
            removeMilestone={milestones.remove}
          />
          <CreateContractFinancialSection
            register={register}
            control={control}
            errors={errors}
          />
        </fieldset>
        {error && (
          <Banner role="alert" variant="danger">
            {error}
          </Banner>
        )}
      </div>
      <CreateContractSummarySidebar
        milestoneCount={milestones.fields.length}
        totalQuantity={total}
        quantityAvailable={listing.quantityAvailable}
        allowed={allowed}
        busy={busy}
      />
    </form>
  )
}

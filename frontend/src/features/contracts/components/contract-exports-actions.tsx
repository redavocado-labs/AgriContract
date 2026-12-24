import { useState } from "react"

import { useAuthStore } from "@/shared/auth/auth-store"
import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { DatePicker } from "@/shared/ui/date-picker"
import { Modal } from "@/shared/ui/modal"
import { SegmentedControl } from "@/shared/ui/segmented-control"
import { useToast } from "@/shared/ui/toast"
import {
  exportMyContractsCsv,
  exportPurchaseListing,
  validatePurchaseListingRange,
  type PurchaseListingFormat,
} from "../api/exports"
import type { ParticipantRole } from "../types/contract"
import { contractError } from "../types/presentation"

function currentMonthBounds(): { from: string; to: string } {
  const now = new Date()
  const year = now.getFullYear()
  const month = now.getMonth()
  const first = new Date(Date.UTC(year, month, 1))
  const last = new Date(Date.UTC(year, month + 1, 0))
  return {
    from: first.toISOString().slice(0, 10),
    to: last.toISOString().slice(0, 10),
  }
}

export function ContractExportsActions({
  role,
  status,
  q,
  needsMySignature,
  filterFrom,
  filterTo,
}: {
  role: ParticipantRole
  status: string
  q?: string
  needsMySignature?: boolean
  filterFrom?: string
  filterTo?: string
}) {
  const roles = useAuthStore((state) => state.roles)
  const isBuyer = roles.includes("BUYER")
  const toast = useToast()

  const [csvBusy, setCsvBusy] = useState(false)
  const [listingOpen, setListingOpen] = useState(false)
  const defaults = currentMonthBounds()
  const [from, setFrom] = useState(defaults.from)
  const [to, setTo] = useState(defaults.to)
  const [format, setFormat] = useState<PurchaseListingFormat>("PDF")
  const [listingBusy, setListingBusy] = useState(false)
  const [listingError, setListingError] = useState("")

  async function handleExportCsv() {
    if (csvBusy) return
    setCsvBusy(true)
    try {
      await exportMyContractsCsv({
        role,
        status: status || undefined,
        q: q || undefined,
        needsMySignature: needsMySignature || undefined,
        from: filterFrom || undefined,
        to: filterTo || undefined,
      })
      toast.add({
        title: "Đã tải xuống tệp CSV danh sách hợp đồng",
        type: "success",
      })
    } catch (failure) {
      toast.add({
        title: contractError(failure),
        type: "error",
      })
    } finally {
      setCsvBusy(false)
    }
  }

  async function handleExportPurchaseListing() {
    if (listingBusy) return
    const validation = validatePurchaseListingRange(from, to)
    if (validation) {
      setListingError(validation)
      return
    }
    setListingBusy(true)
    setListingError("")
    try {
      await exportPurchaseListing({ from, to, format })
      toast.add({
        title: `Đã tải Bảng kê 02/TNDN (${format})`,
        type: "success",
      })
      setListingOpen(false)
    } catch (failure) {
      setListingError(contractError(failure))
    } finally {
      setListingBusy(false)
    }
  }

  return (
    <>
      <Button
        type="button"
        variant="outline"
        disabled={csvBusy}
        onClick={() => void handleExportCsv()}
      >
        <span aria-hidden="true" className="ms text-base">
          download
        </span>
        <span>{csvBusy ? "Đang xuất…" : "Xuất CSV"}</span>
      </Button>

      {isBuyer ? (
        <Button
          type="button"
          variant="outline"
          onClick={() => {
            setListingError("")
            setListingOpen(true)
          }}
        >
          <span aria-hidden="true" className="ms text-base">
            receipt_long
          </span>
          <span>Bảng kê 02/TNDN</span>
        </Button>
      ) : null}

      <Modal
        open={listingOpen}
        onOpenChange={(open) => !listingBusy && setListingOpen(open)}
        title="Xuất Bảng kê thu mua 02/TNDN"
        footer={
          <>
            <Button
              type="button"
              variant="outline"
              disabled={listingBusy}
              onClick={() => setListingOpen(false)}
            >
              <span>Đóng</span>
            </Button>
            <Button
              type="button"
              disabled={listingBusy}
              onClick={() => void handleExportPurchaseListing()}
            >
              <span>{listingBusy ? "Đang tạo tệp…" : "Tải bảng kê"}</span>
            </Button>
          </>
        }
      >
        <div className="space-y-4">
          <p className="text-meta text-text-secondary">
            Mẫu 02/TNDN theo Thông tư 20/2026/TT-BTC cho các đợt đã tất toán mua
            hàng từ hộ sản xuất nông nghiệp (mỗi điểm giao một bảng kê kèm bảng
            tổng hợp).
          </p>

          <div className="grid gap-3 sm:grid-cols-2">
            <DatePicker
              id="purchase-listing-from"
              label="Từ ngày"
              value={from}
              onChange={(e) => setFrom(e.target.value)}
            />
            <DatePicker
              id="purchase-listing-to"
              label="Đến ngày"
              value={to}
              onChange={(e) => setTo(e.target.value)}
            />
          </div>

          <div className="space-y-1.5">
            <span className="text-caption font-medium text-text-secondary">
              Định dạng tệp
            </span>
            <SegmentedControl
              options={[
                { key: "PDF", label: "PDF (mẫu in 02/TNDN)" },
                { key: "XLSX", label: "Excel (XLSX)" },
              ]}
              value={format}
              onChange={(val) => setFormat(val as PurchaseListingFormat)}
              aria-label="Chọn định dạng bảng kê 02/TNDN"
            />
          </div>

          <Banner variant="info">
            Bản PDF để trống ô ký tên và đóng dấu của doanh nghiệp mua;
            AgriContract chỉ tổng hợp dữ liệu đã tất toán và không ký thay.
          </Banner>

          {listingError ? (
            <Banner role="alert" variant="danger">
              {listingError}
            </Banner>
          ) : null}
        </div>
      </Modal>
    </>
  )
}

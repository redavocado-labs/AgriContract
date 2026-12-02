import { useState } from "react"

import { formatDecimalVnd } from "@/shared/lib/decimal-display"
import { vietnamTime } from "@/shared/lib/vietnam-time"
import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { KeyValueList } from "@/shared/ui/key-value-list"
import { StatusBadge } from "@/shared/ui/status-badge"
import { useToast } from "@/shared/ui/toast"
import {
  creditExportErrorMessage,
  getMyCreditExport,
  type CreditExport,
} from "../api/credit-export"

export function SellerCreditExportCard() {
  const toast = useToast()
  const [data, setData] = useState<CreditExport | null>(null)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState("")

  async function handleGenerate() {
    if (busy) return
    setBusy(true)
    setError("")
    try {
      const result = await getMyCreditExport()
      setData(result)
      toast.add({
        title: "Đã tạo bản xác nhận lịch sử giao dịch",
        type: "success",
      })
    } catch (failure) {
      setError(creditExportErrorMessage(failure))
    } finally {
      setBusy(false)
    }
  }

  function handleDownloadJson() {
    if (!data) return
    const blob = new Blob([JSON.stringify(data, null, 2)], {
      type: "application/json;charset=utf-8",
    })
    const url = URL.createObjectURL(blob)
    const link = document.createElement("a")
    link.href = url
    link.download = `xac-nhan-uy-tin-${data.generatedAt.slice(0, 10)}.json`
    document.body.appendChild(link)
    link.click()
    link.remove()
    URL.revokeObjectURL(url)
  }

  return (
    <section
      id="seller-credit-export"
      className="space-y-4 rounded-lg border border-border bg-surface p-5 sm:p-6"
    >
      <div className="grid gap-3 md:grid-cols-[minmax(0,1fr)_auto] md:items-center">
        <div className="min-w-0 space-y-1">
          <div className="flex flex-wrap items-center gap-2">
            <h2 className="text-h3 font-bold text-text-primary">
              Bản xác nhận lịch sử giao dịch (bên bán)
            </h2>
            {data ? <StatusBadge variant="success">Đã tạo</StatusBadge> : null}
          </div>
          <p className="text-caption text-text-secondary">
            Tổng hợp sản lượng, tỷ lệ giao đúng hạn và độ đa dạng đối tác từ các
            hợp đồng đã tất toán để cung cấp cho ngân hàng hoặc đối tác. Mỗi lần
            xuất đều được ghi nhận kiểm toán.
          </p>
        </div>
        <div className="flex shrink-0 flex-wrap gap-2">
          <Button
            type="button"
            variant={data ? "outline" : "default"}
            disabled={busy}
            onClick={() => void handleGenerate()}
          >
            <span>
              {busy
                ? "Đang tổng hợp…"
                : data
                  ? "Tạo bản mới"
                  : "Tạo bản xác nhận"}
            </span>
          </Button>
          {data ? (
            <Button
              type="button"
              variant="outline"
              onClick={handleDownloadJson}
            >
              <span aria-hidden="true" className="ms text-base">
                download
              </span>
              <span>Tải JSON</span>
            </Button>
          ) : null}
        </div>
      </div>

      {error ? (
        <Banner role="alert" variant="warning">
          {error}
        </Banner>
      ) : null}

      {data ? (
        <div className="space-y-3 border-t border-border-soft pt-4">
          <KeyValueList
            layout="stacked"
            variant="plain"
            items={[
              {
                label: "Tổ chức",
                value: data.organizationName ?? data.organizationId,
              },
              {
                label: "Thời điểm tạo",
                value: vietnamTime(data.generatedAt),
              },
              {
                label: "Đợt giao đúng hạn / tổng số đợt tất toán",
                value: `${data.paymentHistory.onTimeMilestones}/${data.paymentHistory.settledMilestones} đợt`,
              },
              {
                label: "Sản lượng & doanh số đã tất toán",
                value: `${data.tradingVolume.settledContracts} hợp đồng · ${new Intl.NumberFormat("vi-VN").format(data.tradingVolume.settledQuantityKg)} kg · ${formatDecimalVnd(data.tradingVolume.settledAmount)} ₫`,
              },
              {
                label: "Vi phạm quy lỗi / lần bị khoá uy tín",
                value: `${data.breaches.attributedBreaches} vi phạm · ${data.breaches.locks} lần khoá`,
              },
              {
                label: "Thâm niên & số đối tác độc lập",
                value: `${data.tenure.activeMonthsSpan} tháng hoạt động · ${data.distinctCounterparties} đối tác độc lập`,
              },
            ]}
          />
          <p className="text-caption text-text-secondary">
            Bản xác nhận lịch sử giao dịch từ AgriContract để tham khảo với tổ
            chức tín dụng hoặc đối tác, không phải điểm tín dụng.
          </p>
        </div>
      ) : null}
    </section>
  )
}

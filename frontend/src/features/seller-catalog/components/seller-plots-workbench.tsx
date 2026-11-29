import { useRef, useState } from "react"
import { newIdempotencyKey } from "@/shared/api/client"
import { vietnamTime } from "@/shared/lib/vietnam-time"
import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { EmptyState } from "@/shared/ui/empty-state"
import { Pagination } from "@/shared/ui/pagination"
import { SelectDropdown } from "@/shared/ui/select-dropdown"
import { Skeleton } from "@/shared/ui/skeleton"
import { StatusBadge } from "@/shared/ui/status-badge"
import { TabsUnderline } from "@/shared/ui/tabs-underline"
import { Textarea } from "@/shared/ui/textarea"
import { TextInput } from "@/shared/ui/text-input"
import { useToast } from "@/shared/ui/toast"
import {
  catalogErrorMessage,
  type PlotImportResult,
  type PlotRegistryItem,
} from "../api/catalog"
import {
  useAddPlotManually,
  useImportPlotsKml,
  useMyPlots,
} from "../hooks/use-seller-catalog"
import { PROVINCE_LABELS, PROVINCES, type ProvinceCode } from "../lib/provinces"

const geoStatusMeta: Record<
  PlotRegistryItem["geoVerificationStatus"],
  { label: string; variant: "warning" | "success" | "neutral" }
> = {
  PENDING: { label: "Chờ kiểm tra rừng", variant: "warning" },
  CHECKED: { label: "Đã kiểm tra nền rừng", variant: "success" },
  UNVERIFIED: { label: "Chưa kết luận nền rừng", variant: "neutral" },
}

const riskMeta: Record<
  NonNullable<PlotRegistryItem["geoRiskLevel"]>,
  { label: string; variant: "success" | "danger" | "warning" }
> = {
  LOW_RISK: { label: "Rủi ro thấp", variant: "success" },
  HIGH_RISK: { label: "Rủi ro cao", variant: "danger" },
  INCONCLUSIVE: { label: "Cần xem xét", variant: "warning" },
}

export function SellerPlotsWorkbench() {
  const [tab, setTab] = useState<"kml" | "gps">("kml")
  const [page, setPage] = useState(0)
  const plots = useMyPlots(page)

  return (
    <div className="space-y-6">
      <section className="space-y-4 rounded-md border border-border bg-surface p-4 sm:p-5">
        <TabsUnderline
          tabs={[
            { key: "kml", label: "Nhập lô đất từ KML" },
            { key: "gps", label: "Ghim tọa độ GPS" },
          ]}
          value={tab}
          onChange={(next) => setTab(next === "gps" ? "gps" : "kml")}
          scrollable
        />
        {tab === "kml" ? <KmlImportForm /> : <ManualPinForm />}
      </section>

      <section
        aria-label="Danh sách lô đất đã đăng ký"
        className="space-y-4 rounded-md border border-border bg-surface p-4 sm:p-5"
      >
        <div className="flex flex-wrap items-center justify-between gap-2">
          <div>
            <h2 className="text-lg">Sổ lô đất của tôi</h2>
            <p className="text-xs text-text-secondary">
              Lô đang ở trạng thái “Chờ kiểm tra rừng” chưa thể chọn khi tạo nguồn hàng.
            </p>
          </div>
          <Button
            type="button"
            variant="outline"
            disabled={plots.isFetching}
            onClick={() => void plots.refetch()}
          >
            Tải lại
          </Button>
        </div>

        {plots.isPending ? (
          <div className="space-y-2">
            <Skeleton className="h-12 w-full" />
            <Skeleton className="h-12 w-full" />
          </div>
        ) : plots.isError ? (
          <Banner
            variant="danger"
            actionLabel="Thử lại"
            onAction={() => void plots.refetch()}
          >
            {catalogErrorMessage(plots.error)}
          </Banner>
        ) : !plots.data?.content.length ? (
          <EmptyState
            title="Chưa có lô đất nào"
            description="Tải tệp KML hoặc ghim tọa độ GPS phía trên để đăng ký lô đất."
          />
        ) : (
          <>
            <div className="hidden overflow-x-auto md:block">
              <table className="w-full border-collapse text-left text-sm">
                <thead>
                  <tr className="border-b-[0.5px] border-border text-xs text-text-secondary">
                    <th className="py-2 pr-3 font-medium">Hộ / Tên lô</th>
                    <th className="py-2 pr-3 font-medium">Tỉnh</th>
                    <th className="py-2 pr-3 font-medium">Hình học</th>
                    <th className="py-2 pr-3 font-medium">Diện tích</th>
                    <th className="py-2 pr-3 font-medium">Kiểm tra nền rừng</th>
                    <th className="py-2 pr-3 font-medium">Mức rủi ro</th>
                    <th className="py-2 font-medium">Ngày nhập</th>
                  </tr>
                </thead>
                <tbody>
                  {plots.data.content.map((item) => {
                    const geo = geoStatusMeta[item.geoVerificationStatus]
                    const risk = item.geoRiskLevel
                      ? riskMeta[item.geoRiskLevel]
                      : null
                    return (
                      <tr
                        key={item.registryEntryId}
                        className="border-b-[0.5px] border-border last:border-b-0"
                      >
                        <td className="py-2.5 pr-3">
                          <div className="font-medium text-text-primary">
                            {item.householdLabel}
                          </div>
                          <div className="font-mono text-[11px] text-text-muted">
                            {item.registryEntryId}
                          </div>
                        </td>
                        <td className="py-2.5 pr-3">
                          {PROVINCE_LABELS[item.declaredProvince] ??
                            item.declaredProvince}
                        </td>
                        <td className="py-2.5 pr-3 text-xs">
                          {item.geometryType} ({item.source === "KML" ? "KML" : "GPS"})
                        </td>
                        <td className="py-2.5 pr-3">
                          {item.areaHectares != null
                            ? `${item.areaHectares.toLocaleString("vi-VN")} ha`
                            : "Điểm (GPS)"}
                        </td>
                        <td className="py-2.5 pr-3">
                          <StatusBadge variant={geo.variant}>
                            {geo.label}
                          </StatusBadge>
                        </td>
                        <td className="py-2.5 pr-3">
                          {risk ? (
                            <StatusBadge variant={risk.variant}>
                              {risk.label}
                            </StatusBadge>
                          ) : (
                            <span className="text-xs text-text-muted">—</span>
                          )}
                        </td>
                        <td className="py-2.5 text-xs text-text-secondary">
                          {vietnamTime(item.importedAt)}
                        </td>
                      </tr>
                    )
                  })}
                </tbody>
              </table>
            </div>

            <div className="space-y-3 md:hidden">
              {plots.data.content.map((item) => {
                const geo = geoStatusMeta[item.geoVerificationStatus]
                const risk = item.geoRiskLevel
                  ? riskMeta[item.geoRiskLevel]
                  : null
                return (
                  <article
                    key={item.registryEntryId}
                    className="space-y-2 rounded-sm border border-border bg-page-bg p-3 text-sm"
                  >
                    <div className="flex flex-wrap items-center justify-between gap-2">
                      <span className="font-medium text-text-primary">
                        {item.householdLabel}
                      </span>
                      <StatusBadge variant={geo.variant}>
                        {geo.label}
                      </StatusBadge>
                    </div>
                    <p className="text-xs text-text-secondary">
                      {PROVINCE_LABELS[item.declaredProvince] ??
                        item.declaredProvince}{" "}
                      · {item.geometryType} ·{" "}
                      {item.areaHectares != null
                        ? `${item.areaHectares.toLocaleString("vi-VN")} ha`
                        : "Điểm GPS"}
                    </p>
                    {risk && (
                      <StatusBadge variant={risk.variant}>
                        {risk.label}
                      </StatusBadge>
                    )}
                  </article>
                )
              })}
            </div>

            {plots.data.totalPages > 1 && (
              <Pagination
                page={page + 1}
                totalPages={plots.data.totalPages}
                onPageChange={(next) => setPage(next - 1)}
              />
            )}
          </>
        )}
      </section>
    </div>
  )
}

function KmlImportForm() {
  const toast = useToast()
  const importer = useImportPlotsKml()
  const [province, setProvince] = useState<ProvinceCode>("DAK_LAK")
  const [kmlText, setKmlText] = useState("")
  const [fileName, setFileName] = useState("")
  const [result, setResult] = useState<PlotImportResult | null>(null)
  const [error, setError] = useState("")
  const keyRef = useRef<string | undefined>(undefined)

  async function onFileSelected(file: File | undefined) {
    if (!file) return
    setFileName(file.name)
    setError("")
    setResult(null)
    if (file.size > 5 * 1024 * 1024) {
      setError("Tệp KML vượt quá 5 MB.")
      return
    }
    const content = await file.text()
    setKmlText(content)
    keyRef.current = undefined
  }

  async function submit(event: React.FormEvent) {
    event.preventDefault()
    setError("")
    setResult(null)
    if (!kmlText.trim()) {
      setError("Vui lòng chọn tệp .kml hoặc dán nội dung KML.")
      return
    }
    if (!keyRef.current) keyRef.current = newIdempotencyKey()
    try {
      const reply = await importer.mutateAsync({
        declaredProvince: province,
        kmlContent: kmlText,
        idempotencyKey: keyRef.current,
      })
      keyRef.current = undefined
      setResult(reply)
      toast.add({
        title: `Đã nhập ${reply.created.length} lô mới, cập nhật ${reply.updated.length} lô`,
        type: "success",
      })
    } catch (failure) {
      keyRef.current = undefined
      setError(catalogErrorMessage(failure))
    }
  }

  return (
    <form className="space-y-4" onSubmit={(event) => void submit(event)}>
      <div className="grid gap-4 sm:grid-cols-2">
        <SelectDropdown
          id="kml-province"
          label="Tỉnh / Thành phố khai báo"
          required
          options={PROVINCES.map((p) => ({ value: p.value, label: p.label }))}
          value={province}
          onChange={(val) => {
            if (val) setProvince(val as ProvinceCode)
          }}
        />
        <div className="flex flex-col">
          <label
            htmlFor="kml-file-input"
            className="mb-1.5 text-[13px] text-text-primary"
          >
            Chọn tệp KML (.kml)
          </label>
          <input
            id="kml-file-input"
            type="file"
            accept=".kml,application/vnd.google-earth.kml+xml,application/xml,text/xml"
            className="rounded-sm border-[0.5px] border-border bg-surface px-3 py-2 text-sm text-text-primary"
            onChange={(event) => void onFileSelected(event.target.files?.[0])}
          />
          {fileName && (
            <span className="mt-1 text-xs text-text-secondary">
              Đã chọn: {fileName}
            </span>
          )}
        </div>
      </div>

      <Textarea
        id="kml-content"
        label="Nội dung KML"
        rows={5}
        placeholder="<kml>...</kml>"
        value={kmlText}
        onChange={(event) => {
          setKmlText(event.target.value)
          keyRef.current = undefined
        }}
      />

      {error && (
        <Banner role="alert" variant="danger">
          {error}
        </Banner>
      )}

      {result && (
        <div className="space-y-2 rounded-sm border border-border bg-page-bg p-3 text-sm">
          <p className="font-medium text-text-primary">
            Kết quả nhập KML: {result.created.length} tạo mới ·{" "}
            {result.updated.length} cập nhật · {result.rejected.length} bị từ chối
          </p>
          {result.rejected.length > 0 && (
            <ul className="list-disc space-y-1 pl-5 text-xs text-danger">
              {result.rejected.map((item, idx) => (
                <li key={`${item.placemark}-${idx}`}>
                  <strong>{item.placemark}:</strong> {item.reason}
                </li>
              ))}
            </ul>
          )}
        </div>
      )}

      <Button type="submit" disabled={importer.isPending}>
        {importer.isPending ? "Đang nhập KML…" : "Nhập lô đất từ KML"}
      </Button>
    </form>
  )
}

function ManualPinForm() {
  const toast = useToast()
  const addPin = useAddPlotManually()
  const [householdLabel, setHouseholdLabel] = useState("")
  const [province, setProvince] = useState<ProvinceCode>("DAK_LAK")
  const [latitude, setLatitude] = useState("")
  const [longitude, setLongitude] = useState("")
  const [areaHectares, setAreaHectares] = useState("")
  const [accuracyMeters, setAccuracyMeters] = useState("")
  const [error, setError] = useState("")
  const [geoInfo, setGeoInfo] = useState("")
  const keyRef = useRef<string | undefined>(undefined)

  function captureGps() {
    setError("")
    setGeoInfo("")
    if (!("geolocation" in navigator)) {
      setError("Trình duyệt không hỗ trợ lấy tọa độ GPS.")
      return
    }
    navigator.geolocation.getCurrentPosition(
      (pos) => {
        setLatitude(pos.coords.latitude.toFixed(6))
        setLongitude(pos.coords.longitude.toFixed(6))
        setAccuracyMeters(String(Math.round(pos.coords.accuracy)))
        setGeoInfo(
          `Đã lấy tọa độ (sai số khoảng ${Math.round(pos.coords.accuracy)} m).`
        )
      },
      () => {
        setError("Không lấy được vị trí GPS. Hãy cấp quyền hoặc nhập tay tọa độ.")
      },
      { enableHighAccuracy: true, timeout: 10_000 }
    )
  }

  async function submit(event: React.FormEvent) {
    event.preventDefault()
    setError("")
    const lat = Number(latitude)
    const lng = Number(longitude)
    const area = Number(areaHectares)
    const acc = accuracyMeters.trim() ? Number(accuracyMeters) : undefined

    if (!householdLabel.trim()) {
      setError("Vui lòng nhập tên hộ / nhãn lô đất.")
      return
    }
    if (!Number.isFinite(lat) || !Number.isFinite(lng)) {
      setError("Vĩ độ và kinh độ phải là số hợp lệ.")
      return
    }
    if (!Number.isFinite(area) || area <= 0) {
      setError("Diện tích phải lớn hơn 0 ha.")
      return
    }
    if (!keyRef.current) keyRef.current = newIdempotencyKey()
    try {
      await addPin.mutateAsync({
        input: {
          householdLabel,
          latitude: lat,
          longitude: lng,
          areaHectares: area,
          accuracyMeters: acc,
          declaredProvince: province,
        },
        idempotencyKey: keyRef.current,
      })
      keyRef.current = undefined
      setHouseholdLabel("")
      setAreaHectares("")
      toast.add({ title: "Đã lưu lô đất GPS", type: "success" })
    } catch (failure) {
      keyRef.current = undefined
      setError(catalogErrorMessage(failure))
    }
  }

  return (
    <form className="space-y-4" onSubmit={(event) => void submit(event)}>
      <div className="flex flex-wrap items-center justify-between gap-3">
        <p className="text-xs text-text-secondary">
          Dành cho hộ đơn lẻ dưới 4 ha. Lô trên 4 ha cần nhập đa giác từ tệp KML.
        </p>
        <Button type="button" variant="outline" onClick={captureGps}>
          Lấy tọa độ từ trình duyệt
        </Button>
      </div>

      {geoInfo && <Banner variant="info">{geoInfo}</Banner>}

      <div className="grid gap-4 sm:grid-cols-2">
        <TextInput
          id="pin-label"
          label="Tên hộ / nhãn lô"
          required
          placeholder="Ví dụ: Hộ Nguyễn Văn A - Thôn 4"
          value={householdLabel}
          onChange={(event) => setHouseholdLabel(event.target.value)}
        />
        <SelectDropdown
          id="pin-province"
          label="Tỉnh / Thành phố khai báo"
          required
          options={PROVINCES.map((p) => ({ value: p.value, label: p.label }))}
          value={province}
          onChange={(val) => {
            if (val) setProvince(val as ProvinceCode)
          }}
        />
        <TextInput
          id="pin-lat"
          label="Vĩ độ (Latitude)"
          required
          placeholder="12.6667"
          value={latitude}
          onChange={(event) => setLatitude(event.target.value)}
        />
        <TextInput
          id="pin-lng"
          label="Kinh độ (Longitude)"
          required
          placeholder="108.0500"
          value={longitude}
          onChange={(event) => setLongitude(event.target.value)}
        />
        <TextInput
          id="pin-area"
          label="Diện tích ước tính"
          unit="ha"
          required
          placeholder="1.5"
          value={areaHectares}
          onChange={(event) => setAreaHectares(event.target.value)}
        />
        <TextInput
          id="pin-acc"
          label="Sai số GPS"
          unit="m"
          placeholder="15"
          value={accuracyMeters}
          onChange={(event) => setAccuracyMeters(event.target.value)}
        />
      </div>

      {error && (
        <Banner role="alert" variant="danger">
          {error}
        </Banner>
      )}

      <Button type="submit" disabled={addPin.isPending}>
        {addPin.isPending ? "Đang lưu…" : "Lưu điểm GPS"}
      </Button>
    </form>
  )
}

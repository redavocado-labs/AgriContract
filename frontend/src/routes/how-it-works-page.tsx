import { useState } from "react"
import { Link } from "react-router-dom"

import {
  HOW_IT_WORKS_STEPS,
  PERSPECTIVE_OPTIONS,
  type ViewerPerspective,
} from "@/shared/content/how-it-works-steps"
import { PublicShell, TwoColumn } from "@/shared/layout"
import { cn } from "@/shared/lib/utils"
import { Banner } from "@/shared/ui/banner"
import { Button, buttonVariants } from "@/shared/ui/button"
import { KeyValueList } from "@/shared/ui/key-value-list"
import { SegmentedControl } from "@/shared/ui/segmented-control"
import { StatusBadge } from "@/shared/ui/status-badge"
import { Stepper } from "@/shared/ui/stepper"
import { PublicHeader } from "./layouts/public-header"

export function HowItWorksPage() {
  const [perspective, setPerspective] = useState<ViewerPerspective>("BUYER")
  const [activeIndex, setActiveIndex] = useState(0)
  const [completed, setCompleted] = useState(false)

  const current = HOW_IT_WORKS_STEPS[activeIndex] ?? HOW_IT_WORKS_STEPS[0]!
  const note = current.byRole[perspective]

  function selectStep(index: number) {
    setActiveIndex(index)
    setCompleted(false)
  }

  return (
    <PublicShell header={<PublicHeader />}>
      <title>Cách hoạt động — AgriContract</title>

      <div className="space-y-12">
        <section className="animate-fade-up grid grid-cols-1 items-center gap-8 rounded-lg border border-border bg-surface p-6 lg:grid-cols-2 lg:p-8">
          <div className="space-y-4">
            <StatusBadge variant="info">Quy trình 6 bước theo vai trò</StatusBadge>
            <h1 className="text-display font-bold text-text-primary">
              Từ lúc bắt tay đến khi tiền về tài khoản
            </h1>
            <p className="text-body text-text-secondary">
              Chọn đúng vai trò của bạn bên dưới để xem bước nào đến lượt mình thao tác và hệ thống bảo vệ bạn ở điểm nào.
            </p>
          </div>
          <figure className="group overflow-hidden rounded-lg border border-border-soft bg-surface-subtle">
            <img
              src="/images/coffee-harvest.jpg"
              alt="Nông dân thu hoạch quả cà phê chín đỏ chuẩn bị giao theo từng đợt hợp đồng"
              className="aspect-video w-full object-cover transition-transform duration-500 group-hover:scale-105"
            />
          </figure>
        </section>

        <section className="animate-fade-up-1 space-y-6 rounded-lg border border-border bg-surface p-6 lg:p-8">
          <div className="flex flex-wrap items-center justify-between gap-4 border-b border-border-soft pb-5">
            <div className="space-y-1">
              <h2 className="text-h2 font-bold text-text-primary">
                Xem quy trình theo góc nhìn của bạn
              </h2>
              <p className="text-meta text-text-secondary">
                Các bước có chấm xanh là lúc đến lượt vai trò bạn chọn hành động.
              </p>
            </div>
            <SegmentedControl
              options={PERSPECTIVE_OPTIONS}
              value={perspective}
              onChange={(val) => setPerspective(val as ViewerPerspective)}
              aria-label="Chọn vai trò xem quy trình"
            />
          </div>

          <div
            role="tablist"
            aria-label="Chọn bước trong vòng đời hợp đồng"
            className="no-scrollbar flex gap-2 overflow-x-auto pb-1"
          >
            {HOW_IT_WORKS_STEPS.map((step, index) => {
              const isActive = index === activeIndex
              const isYourTurn = step.byRole[perspective].yourTurn
              return (
                <button
                  key={step.num}
                  type="button"
                  role="tab"
                  aria-selected={isActive}
                  onClick={() => selectStep(index)}
                  className={cn(
                    "flex min-h-11 shrink-0 cursor-pointer items-center gap-2 rounded-md border px-4 text-meta font-semibold whitespace-nowrap transition-all duration-200",
                    isActive
                      ? "border-primary bg-primary text-primary-foreground"
                      : "border-border-strong bg-surface text-text-primary hover:bg-surface-muted"
                  )}
                >
                  <span className="font-mono">{step.num}</span>
                  <span>{step.short}</span>
                  {isYourTurn ? (
                    <span
                      aria-hidden="true"
                      className={cn(
                        "size-2 rounded-full",
                        isActive ? "bg-primary-foreground" : "bg-info"
                      )}
                    />
                  ) : null}
                </button>
              )
            })}
          </div>

          <Stepper
            steps={HOW_IT_WORKS_STEPS.map((s) => ({ label: s.short }))}
            current={completed ? HOW_IT_WORKS_STEPS.length + 1 : activeIndex + 1}
          />

          <div key={`${perspective}-${current.num}`} className="animate-fade-up">
            <TwoColumn
              aside={
                <KeyValueList
                  layout="stacked"
                  items={[
                    {
                      label: "Bạn được bảo vệ thế nào",
                      value: note.protection,
                      tone: "primary",
                    },
                    { label: "Bằng chứng lưu lại", value: current.evidence },
                    { label: "Kết quả bước này", value: current.outcome, tone: "ok" },
                  ]}
                />
              }
            >
              <div className="flex h-full flex-col justify-between gap-5 rounded-lg border border-border-soft bg-surface-subtle p-5">
                <div className="space-y-4">
                  <div className="flex flex-wrap items-center justify-between gap-2">
                    <div className="flex items-center gap-3">
                      <span className="flex size-11 items-center justify-center rounded-md bg-primary-tint text-primary">
                        <span className="ms text-2xl">{current.icon}</span>
                      </span>
                      <div>
                        <div className="font-mono text-caption font-semibold text-primary">
                          {`Bước ${current.num} / 06`}
                        </div>
                        <h3 className="text-h2 font-bold text-text-primary">
                          {current.title}
                        </h3>
                      </div>
                    </div>
                    <StatusBadge variant={note.yourTurn ? "info" : "neutral"}>
                      {note.yourTurn
                        ? "Đến lượt bạn thao tác"
                        : "Hệ thống / Bên kia xử lý"}
                    </StatusBadge>
                  </div>

                  <p className="text-body text-text-secondary">{note.action}</p>

                  {completed ? (
                    <Banner variant="success">
                      Bạn đã xem hết 6 bước theo vai trò đã chọn. Bạn có thể đổi sang vai trò khác ở trên để xem phía đối tác.
                    </Banner>
                  ) : null}
                </div>

                <div className="flex flex-wrap items-center justify-between gap-3 pt-2">
                  <Button
                    type="button"
                    variant="outline"
                    disabled={activeIndex === 0}
                    onClick={() => selectStep(Math.max(0, activeIndex - 1))}
                  >
                    <span>← Bước trước</span>
                  </Button>
                  {activeIndex === HOW_IT_WORKS_STEPS.length - 1 ? (
                    completed ? (
                      <Button
                        type="button"
                        variant="outline"
                        onClick={() => selectStep(0)}
                      >
                        <span>Xem lại từ bước 1</span>
                      </Button>
                    ) : (
                      <Button
                        type="button"
                        onClick={() => setCompleted(true)}
                      >
                        <span>Hoàn thành</span>
                      </Button>
                    )
                  ) : (
                    <Button
                      type="button"
                      onClick={() =>
                        selectStep(
                          Math.min(HOW_IT_WORKS_STEPS.length - 1, activeIndex + 1)
                        )
                      }
                    >
                      <span>Bước tiếp theo →</span>
                    </Button>
                  )}
                </div>
              </div>
            </TwoColumn>
          </div>
        </section>

        <Banner variant="info">
          Nguyên tắc bất biến: Cáo buộc từ một phía không bao giờ tự động trừ tiền hay khoá uy tín.
          Mọi hậu quả tài chính chỉ chạy sau phán quyết cuối cùng.
        </Banner>

        <section className="flex flex-col items-start justify-between gap-4 rounded-lg border border-border bg-surface p-6 sm:flex-row sm:items-center">
          <div className="space-y-1">
            <h2 className="text-h2 font-bold text-text-primary">
              Thử tính dòng tiền ký quỹ cho hợp đồng của bạn?
            </h2>
            <p className="text-meta text-text-secondary">
              Dùng bảng mô phỏng ký quỹ trực tiếp hoặc vào sàn xem nguồn hàng đang mở bán.
            </p>
          </div>
          <div className="flex w-full flex-col gap-3 sm:w-auto sm:flex-row">
            <Link to="/escrow" className={buttonVariants({ size: "lg" })}>
              <span>Mô phỏng ký quỹ</span>
            </Link>
            <Link
              to="/listings"
              className={buttonVariants({ variant: "outline", size: "lg" })}
            >
              <span>Xem sàn nguồn hàng</span>
            </Link>
          </div>
        </section>
      </div>
    </PublicShell>
  )
}

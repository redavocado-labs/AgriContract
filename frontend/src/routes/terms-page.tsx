import { Link } from "react-router-dom"

import { CONSENT_SCOPE_LABEL, useConsentStatement } from "@/features/consents"
import { PublicShell, TwoColumn } from "@/shared/layout"
import { Banner } from "@/shared/ui/banner"
import { buttonVariants } from "@/shared/ui/button"
import { ContentHashDisplay } from "@/shared/ui/content-hash-display"
import { ErrorState } from "@/shared/ui/error-state"
import { KeyValueList } from "@/shared/ui/key-value-list"
import { Skeleton } from "@/shared/ui/skeleton"
import { StatusBadge } from "@/shared/ui/status-badge"
import { PublicHeader } from "./layouts/public-header"

const TERMS_SECTIONS = [
  {
    title: "1. Phạm vi hoạt động của nền tảng",
    body: "AgriContract cung cấp hạ tầng đàm phán, ký kết hợp đồng mua bán cà phê có mã vân tay điều khoản, theo dõi giao hàng theo từng đợt và điều phối ký quỹ trung gian. Nền tảng không phải bên mua hoặc bên bán hàng hoá.",
  },
  {
    title: "2. Ký quỹ, giải ngân và đối soát",
    body: "Hợp đồng chỉ có hiệu lực sau khi hai bên ký xác thực OTP trên cùng một mã vân tay điều khoản và hoàn tất khoá tiền cọc. Tiền các đợt được khoá trước ngày giao hàng theo lịch và chỉ giải ngân khi có xác nhận nhận hàng hoặc phán quyết cuối cùng. Hợp đồng chỉ đóng sau khi tổng số dư đang khoá về đúng 0 ₫.",
  },
  {
    title: "3. Giám định độc lập và giải quyết tranh chấp",
    body: "Cáo buộc đơn phương không bao giờ tự động trừ tiền hay khoá uy tín. Khi phát sinh bất đồng về khối lượng hoặc chất lượng, hai bên có thể thoả thuận trực tiếp hoặc chuyển sang giám định độc lập mù. Quyết định có quy lỗi và chế tài chờ hết cửa sổ phản đối 2 ngày làm việc trước khi thực thi.",
  },
  {
    title: "4. Quản lý đồng ý, hồ sơ tổ chức và dữ liệu EUDR",
    body: "Các mục đồng ý tuỳ chọn (như tự động giới thiệu nguồn hàng hoặc chia sẻ bản gốc giấy tờ vùng trồng) có thể bật hoặc rút lại bất cứ lúc nào trong Hồ sơ doanh nghiệp. Kết quả sàng lọc EUDR 3 tầng chỉ hỗ trợ thẩm định (due diligence) và không thay thế xác nhận tuân thủ pháp lý.",
  },
]

export function TermsPage() {
  const statementQuery = useConsentStatement("TERMS_OF_USE")
  const statement = statementQuery.data

  return (
    <PublicShell header={<PublicHeader />}>
      <title>Điều khoản sử dụng — AgriContract</title>

      <div className="space-y-6">
        <header className="space-y-2 border-b border-border-soft pb-5">
          <div className="flex flex-wrap items-center gap-2">
            <h1 className="text-display font-bold text-text-primary">
              Điều khoản sử dụng
            </h1>
            {statement ? (
              <StatusBadge variant="info">
                {`Phiên bản ${statement.statementVersion}`}
              </StatusBadge>
            ) : null}
          </div>
          <p className="text-body text-text-secondary">
            Văn bản công khai áp dụng cho mọi tổ chức và cá nhân tham gia giao
            dịch trên nền tảng AgriContract.
          </p>
        </header>

        <TwoColumn
          aside={
            <>
              <section className="space-y-4 rounded-lg border border-border bg-surface p-5">
                <h2 className="text-h3 font-bold text-text-primary">
                  Thông tin phiên bản
                </h2>
                {statementQuery.isPending ? (
                  <Skeleton className="h-24 w-full" />
                ) : statement ? (
                  <div className="space-y-4">
                    <KeyValueList
                      layout="stacked"
                      variant="plain"
                      items={[
                        {
                          label: "Phiên bản hiệu lực",
                          value: statement.statementVersion,
                        },
                        {
                          label: "Phạm vi áp dụng",
                          value: CONSENT_SCOPE_LABEL[statement.scopeType],
                        },
                        {
                          label: "Trạng thái bắt buộc",
                          value:
                            "Có hiệu lực trong suốt thời gian tài khoản hoạt động",
                        },
                      ]}
                    />
                    <div className="space-y-1.5 border-t border-border-soft pt-3">
                      <p className="text-caption font-medium text-text-secondary">
                        Mã băm văn bản (SHA-256)
                      </p>
                      <ContentHashDisplay
                        className="max-w-full break-all"
                        hash={statement.statementHash}
                      />
                    </div>
                  </div>
                ) : null}
              </section>

              <section className="space-y-3 rounded-lg border border-border bg-surface p-5">
                <h2 className="text-h3 font-bold text-text-primary">
                  Tài liệu liên quan
                </h2>
                <div className="flex flex-col gap-2">
                  <Link
                    to="/how-it-works"
                    className={buttonVariants({
                      variant: "outline",
                      className: "w-full justify-start",
                    })}
                  >
                    <span>Quy trình giao dịch 6 bước</span>
                  </Link>
                  <Link
                    to="/escrow"
                    className={buttonVariants({
                      variant: "outline",
                      className: "w-full justify-start",
                    })}
                  >
                    <span>Cơ chế ký quỹ &amp; giải ngân</span>
                  </Link>
                  <Link
                    to="/account"
                    className={buttonVariants({
                      variant: "outline",
                      className: "w-full justify-start",
                    })}
                  >
                    <span>Quản lý đồng ý trong tài khoản</span>
                  </Link>
                </div>
              </section>
            </>
          }
        >
          <section className="space-y-4 rounded-lg border border-border bg-surface p-5 sm:p-6">
            <h2 className="text-h3 font-bold text-text-primary">
              Nội dung cam kết hiện hành
            </h2>

            {statementQuery.isPending ? (
              <Skeleton className="h-24 w-full" />
            ) : statementQuery.isError ? (
              <ErrorState
                error={statementQuery.error}
                title="Không tải được văn bản điều khoản"
                description="Vui lòng thử tải lại sau ít phút."
                onRetry={() => void statementQuery.refetch()}
              />
            ) : statement ? (
              <Banner variant="info">{statement.text}</Banner>
            ) : null}

            <div className="divide-y divide-border-soft pt-2">
              {TERMS_SECTIONS.map((section) => (
                <article
                  key={section.title}
                  className="space-y-1.5 py-4 first:pt-0 last:pb-0"
                >
                  <h3 className="text-body-sm font-semibold text-text-primary">
                    {section.title}
                  </h3>
                  <p className="text-meta text-text-secondary">
                    {section.body}
                  </p>
                </article>
              ))}
            </div>
          </section>
        </TwoColumn>
      </div>
    </PublicShell>
  )
}

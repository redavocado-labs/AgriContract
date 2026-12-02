import { Link } from "react-router-dom"

import { BrandLogo } from "@/shared/ui/brand-logo"

function Footer() {
  return (
    <footer className="bg-console-bg text-primary-foreground/80">
      <div className="mx-auto flex w-full max-w-(--container-public) flex-wrap items-start justify-between gap-8 px-4 py-10 sm:px-6">
        <div className="space-y-3">
          <BrandLogo inverted size="md" showTagline />
          <p className="max-w-xs text-caption text-primary-foreground/75">
            Giao dịch cà phê theo hợp đồng có ký quỹ bảo chứng.
          </p>
        </div>

        <div className="flex flex-wrap gap-x-12 gap-y-6 text-meta">
          <div className="flex flex-col gap-2">
            <span className="font-semibold text-primary-foreground">
              Sản phẩm
            </span>
            <Link to="/listings" className="hover:text-primary-foreground">
              Sàn nguồn hàng
            </Link>
            <Link to="/prices" className="hover:text-primary-foreground">
              Bảng giá tham khảo
            </Link>
            <Link to="/how-it-works" className="hover:text-primary-foreground">
              Cách hoạt động
            </Link>
          </div>
          <div className="flex flex-col gap-2">
            <span className="font-semibold text-primary-foreground">
              Tuân thủ
            </span>
            <Link to="/escrow" className="hover:text-primary-foreground">
              Ký quỹ &amp; giải ngân
            </Link>
            <Link to="/terms" className="hover:text-primary-foreground">
              Điều khoản sử dụng
            </Link>
            <span>Giải quyết tranh chấp</span>
            <span>EUDR &amp; truy xuất</span>
          </div>
        </div>
      </div>

      <div className="border-t border-primary-foreground/10">
        <div className="mx-auto w-full max-w-(--container-public) px-4 py-4 text-caption text-primary-foreground/70 sm:px-6">
          © 2026 AgriContract. Giá hiển thị là giá tham khảo, không phải giá giao
          dịch trên nền tảng.
        </div>
      </div>
    </footer>
  )
}

export { Footer }

import { Button } from "@/shared/ui/button"

function ResetSuccessCard({ onLogin }: { onLogin: () => void }) {
  return (
    <div className="w-[480px] bg-surface rounded-auth-card shadow-auth-card p-11">
      {/* Icon */}
      <div className="mb-5 flex size-14 items-center justify-center rounded-lg bg-success-tint">
        <span className="ms text-h1 text-success">check</span>
      </div>

      <div className="mb-2 text-money font-medium text-text-primary">Đã đặt lại mật khẩu</div>
      <div className="mb-6 text-sm leading-[1.65] text-text-secondary">
        Mật khẩu của bạn đã được cập nhật. Mọi phiên đăng nhập cũ đã bị đăng xuất để bảo vệ tài
        khoản. Đăng nhập lại bằng mật khẩu mới.
      </div>

      <Button
        type="button"
        onClick={onLogin}
        className="h-[46px] w-full rounded-md text-body-sm"
      >
        Đăng nhập
      </Button>
    </div>
  )
}

export { ResetSuccessCard }

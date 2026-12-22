import { Banner } from "@/shared/ui/banner"

export function VerificationBanner({ status }: { status: string | null }) {
  if (status === "VERIFIED") return null
  return (
    <Banner variant={status === "REJECTED" ? "danger" : "warning"}>
      {status === "PENDING"
        ? "Hồ sơ đang chờ Bộ phận vận hành xác minh. Bạn vẫn có thể xem thông tin, nhưng chưa được tạo hoặc ký hợp đồng."
        : status === "REJECTED"
          ? "Hồ sơ chưa được chấp thuận. Vui lòng liên hệ Bộ phận vận hành để được hướng dẫn. Bạn vẫn có thể xem thông tin, nhưng chưa được tạo hoặc ký hợp đồng."
          : "Chưa xác định được trạng thái xác minh. Bạn vẫn có thể xem thông tin; chức năng tạo và ký hợp đồng tạm thời bị khóa."}
    </Banner>
  )
}

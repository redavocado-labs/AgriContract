export type EscrowScenarioKey = "clean" | "shortfall" | "dispute" | "force_majeure"

export const ESCROW_PRESET_VOLUMES = [
  { key: "5000", label: "5.000 kg" },
  { key: "12000", label: "12.000 kg" },
  { key: "25000", label: "25.000 kg" },
]

export const ESCROW_PRESET_MILESTONES = [
  { key: "1", label: "1 đợt" },
  { key: "2", label: "2 đợt" },
  { key: "3", label: "3 đợt" },
  { key: "4", label: "4 đợt" },
]

export const ESCROW_SCENARIOS: {
  key: EscrowScenarioKey
  label: string
  badge: string
  tone: "success" | "warning" | "info" | "danger"
  summary: string
  sellerRatio: number
  reputationNote: string
}[] = [
  {
    key: "clean",
    label: "Hàng đạt chuẩn",
    badge: "Tất toán sạch",
    tone: "success",
    summary:
      "Bên mua xác nhận hàng đạt. Hệ thống giải ngân 100 % giá trị đợt cho bên bán ngay sau khi xác nhận.",
    sellerRatio: 1,
    reputationNote: "Cả hai bên tăng điểm hoàn thành hợp đồng.",
  },
  {
    key: "shortfall",
    label: "Giao thiếu 10 %",
    badge: "Thanh toán theo thực giao",
    tone: "warning",
    summary:
      "Bên bán chỉ giao 90 % khối lượng cam kết. Hệ thống trả theo khối lượng thực giao và hoàn 10 % còn lại cho bên mua.",
    sellerRatio: 0.9,
    reputationNote:
      "Nếu thiếu vượt ngưỡng phạt mà không có lý do bất khả kháng, Trọng tài xem xét chế tài.",
  },
  {
    key: "dispute",
    label: "Giảm giá 15 % sau giám định",
    badge: "Theo biên bản độc lập",
    tone: "warning",
    summary:
      "Giám định viên độc lập xác nhận độ ẩm vượt ngưỡng trong biên cho phép trừ tiền 15 %. Tiền chạy sau cửa sổ phản đối 2 ngày làm việc.",
    sellerRatio: 0.85,
    reputationNote: "Phán quyết ghi bất biến; bên thua chịu phí giám định.",
  },
  {
    key: "force_majeure",
    label: "Bất khả kháng (thiên tai)",
    badge: "Miễn trách nhiệm",
    tone: "info",
    summary:
      "Trọng tài chấp thuận sự kiện bất khả kháng làm mất trắng đợt giao. Toàn bộ tiền đợt hoàn về cho bên mua.",
    sellerRatio: 0,
    reputationNote: "Không phạt tiền, không trừ điểm uy tín của hai bên.",
  },
]

export const ESCROW_GUARANTEES = [
  {
    icon: "gavel",
    title: "Cáo buộc không bao giờ trừ tiền",
    body: "Chỉ phán quyết cuối cùng sau cửa sổ phản đối 2 ngày làm việc mới kích hoạt lệnh chi trả chế tài hoặc ảnh hưởng uy tín.",
  },
  {
    icon: "receipt_long",
    title: "Đối soát 0 ₫ trước khi đóng",
    body: "Hợp đồng chỉ khép lại khi tổng tiền đang khoá trên sổ cái về đúng 0 ₫ — không để sót hay treo tiền của bất kỳ bên nào.",
  },
  {
    icon: "verified_user",
    title: "Sổ cái chỉ ghi thêm",
    body: "Mọi bút toán khoá, giải ngân và hoàn tiền đều không thể sửa hay xoá; số dư luôn được tính lại trực tiếp từ sổ cái.",
  },
]

export const ESCROW_UNIT_PRICE_VND = 118_900
export const ESCROW_DEPOSIT_RATE = 0.1

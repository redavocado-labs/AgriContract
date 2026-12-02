export const HOME_PILLARS = [
  {
    icon: "lock",
    title: "Ký quỹ theo từng đợt giao",
    body: "Tiền cọc và tiền hàng được khoá trước khi xuất kho. Xác nhận đạt là giải ngân tự động.",
  },
  {
    icon: "verified",
    title: "Giám định độc lập khi bất đồng",
    body: "Tranh chấp độ ẩm, tạp chất hay khối lượng do đơn vị kiểm định độc lập lấy mẫu và ký số kết luận.",
  },
  {
    icon: "forest",
    title: "Truy xuất vùng trồng EUDR",
    body: "Gắn toạ độ/KML lô đất với 3 lớp sàng lọc rừng và bộ hồ sơ pháp lý tách biệt cho nhà xuất khẩu.",
  },
]

export const HOME_GUARANTEES = [
  {
    label: "Cơ chế tiền",
    value: "100 % ký quỹ",
    tone: "locked" as const,
    note: "Khoá trước khi giao",
  },
  {
    label: "Cửa sổ phản đối",
    value: "2 ngày",
    tone: "primary" as const,
    note: "Ngày làm việc",
  },
  {
    label: "Giám định độc lập",
    value: "2 cấp",
    tone: undefined,
    note: "Level 1.5 & Level 2",
  },
  {
    label: "Nhật ký bằng chứng",
    value: "Bất biến",
    tone: "ok" as const,
    note: "Kiểm toán toàn chuỗi",
  },
]

export const HOME_LIFECYCLE_STEPS = [
  { label: "Thoả thuận & ký OTP", when: "Khớp mã vân tay" },
  { label: "Khoá cọc bảo chứng", when: "Kích hoạt hợp đồng" },
  { label: "Giao & nghiệm thu", when: "Cân đo theo đợt" },
  { label: "Tự động giải ngân", when: "Đối soát 0 ₫" },
]

export const HOME_ROLE_CARDS = [
  {
    key: "buyer" as const,
    badge: "Bên mua & xuất khẩu",
    variant: "info" as const,
    title: "Tìm nguồn cà phê đạt chuẩn, khoá nguồn theo đợt",
    body: "Đối chiếu vùng trồng, xem uy tín bên bán và báo giá thử trước khi gửi đề nghị.",
    cta: "Vào sàn nguồn hàng",
    to: "/listings",
  },
  {
    key: "seller" as const,
    badge: "HTX & người bán",
    variant: "success" as const,
    title: "Bán theo hợp đồng chắc tiền, giải ngân từng đợt",
    body: "Đăng ký tổ chức, nhập lô đất KML/GPS và mở bán với cơ chế bảo chứng tiền hàng.",
    cta: "Đăng ký mở bán ngay",
    to: "/register",
  },
]

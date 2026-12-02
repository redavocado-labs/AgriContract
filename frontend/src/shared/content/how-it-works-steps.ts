export type ViewerPerspective = "BUYER" | "SELLER" | "INDEPENDENT"

export interface PerspectiveNote {
  yourTurn: boolean
  action: string
  protection: string
}

export const PERSPECTIVE_OPTIONS: { key: ViewerPerspective; label: string }[] = [
  { key: "BUYER", label: "Tôi là Bên mua" },
  { key: "SELLER", label: "Tôi là Bên bán / HTX" },
  { key: "INDEPENDENT", label: "Giám định & Trọng tài" },
]

export const HOW_IT_WORKS_STEPS: {
  num: string
  short: string
  icon: string
  title: string
  evidence: string
  outcome: string
  byRole: Record<ViewerPerspective, PerspectiveNote>
}[] = [
  {
    num: "01",
    short: "Thoả thuận",
    icon: "forum",
    title: "Thoả thuận điều khoản",
    evidence: "Mã vân tay điều khoản lưu bất biến",
    outcome: "Hai bên chốt cùng một bản điều khoản trước khi ký",
    byRole: {
      BUYER: {
        yourTurn: true,
        action:
          "Chọn nguồn hàng, báo giá thử rồi gửi đề nghị kèm khối lượng, lịch chia đợt và ngưỡng chất lượng.",
        protection:
          "Hệ thống tự đối chiếu tồn kho và vùng trồng; mỗi lần chỉnh sửa đều sinh mã vân tay mới để tránh tráo điều khoản.",
      },
      SELLER: {
        yourTurn: true,
        action:
          "Xem uy tín bên mua, thương lượng lại lịch giao hoặc đơn giá nếu cần trước khi bước sang ký.",
        protection:
          "Bạn có thể rút đề nghị bất cứ lúc nào trước chữ ký thứ hai mà không bị phạt hay ảnh hưởng uy tín.",
      },
      INDEPENDENT: {
        yourTurn: false,
        action: "Chưa tham gia ở giai đoạn đàm phán giữa hai bên.",
        protection:
          "Toàn bộ điều khoản chất lượng và dung sai được khoá rõ ràng làm căn cứ đối chiếu nếu sau này phát sinh tranh chấp.",
      },
    },
  },
  {
    num: "02",
    short: "Ký & khoá cọc",
    icon: "lock",
    title: "Ký OTP & khoá cọc kích hoạt",
    evidence: "Bản ghi chữ ký OTP & bút toán khoá cọc",
    outcome: "Hợp đồng chỉ bắt đầu chạy sau khi tiền cọc khoá thành công",
    byRole: {
      BUYER: {
        yourTurn: true,
        action:
          "Xác nhận đồng ý điều khoản bằng mã OTP và đảm bảo đủ tiền cọc để hệ thống khoá kích hoạt.",
        protection:
          "Tiền cọc nằm ở tài khoản trung gian, không chuyển thẳng cho bên bán; nếu kích hoạt lỗi thì hoàn đủ về đúng chủ.",
      },
      SELLER: {
        yourTurn: true,
        action:
          "Ký xác thực OTP trên đúng cùng mã vân tay điều khoản và khoá phần cọc bên bán (nếu hợp đồng có quy định).",
        protection:
          "Bạn chỉ phải chuẩn bị giao hàng sau khi hệ thống xác nhận hợp đồng đã kích hoạt và cọc đã khoá xong.",
      },
      INDEPENDENT: {
        yourTurn: false,
        action: "Không can thiệp việc ký kết hay kích hoạt hợp đồng.",
        protection:
          "Chữ ký OTP, thời điểm ký và mã vân tay điều khoản được lưu bất biến trong chuỗi nhật ký.",
      },
    },
  },
  {
    num: "03",
    short: "Giao từng đợt",
    icon: "local_shipping",
    title: "Khoá tiền đợt, cân & nhận hàng",
    evidence: "Phiếu cân, ảnh thực địa & lịch sử sửa trong 1 giờ",
    outcome: "Mỗi đợt ghi nhận đủ số cân hai phía theo giờ Việt Nam",
    byRole: {
      BUYER: {
        yourTurn: true,
        action:
          "Khoá tiền cho đợt trước ngày giao theo lịch; khi hàng tới kho thì ghi nhận khối lượng nhận và xác nhận đạt hoặc báo vấn đề.",
        protection:
          "Tiền chỉ giải ngân khi bạn xác nhận đạt (hoặc hết cửa sổ kiểm hàng mà không báo lỗi).",
      },
      SELLER: {
        yourTurn: true,
        action:
          "Chỉ xuất hàng khi thấy tiền đợt đã khoá; nhập số cân thực tế kèm phiếu cân/ảnh (có 1 giờ sửa nếu gõ nhầm).",
        protection:
          "Nếu bên mua khoá tiền trễ, hạn giao của bạn được tự động lùi tương ứng — không bị tính giao trễ oan.",
      },
      INDEPENDENT: {
        yourTurn: false,
        action: "Chỉ vào cuộc nếu đợt giao phát sinh bất đồng.",
        protection:
          "Mọi tệp phiếu cân và ảnh đều được quét an toàn và gắn dấu thời gian cố định ngay lúc tải lên.",
      },
    },
  },
  {
    num: "04",
    short: "Giám định",
    icon: "verified",
    title: "Giám định độc lập khi có bất đồng",
    evidence: "Biên bản giám định ký số kèm mã băm báo cáo",
    outcome: "Có số liệu đo độc lập thay vì hai bên tranh cãi bằng lời",
    byRole: {
      BUYER: {
        yourTurn: true,
        action:
          "Giữ riêng lô hàng tại kho để giám định viên lấy mẫu; trong lúc chờ vẫn có thể chủ động thoả thuận con số với bên bán.",
        protection:
          "Giám định viên được phân công ngẫu nhiên và không thấy tên hay điểm uy tín của hai bên.",
      },
      SELLER: {
        yourTurn: true,
        action:
          "Phản hồi báo vấn đề (chấp nhận hoặc yêu cầu giám định độc lập) trong thời hạn quy định.",
        protection:
          "Nếu không đồng ý kết quả lần đầu, bên bị quy lỗi có quyền phản đối 1 lần trong 2 ngày làm việc.",
      },
      INDEPENDENT: {
        yourTurn: true,
        action:
          "Giám định viên tới kho đo mẫu mù và ký nộp biên bản; Trọng tài viên đối chiếu biên bản và duyệt phán quyết.",
        protection:
          "Quy trình mù và cửa sổ phản đối 2 ngày làm việc đảm bảo không cá nhân nào có thể tự ý xử ép một bên.",
      },
    },
  },
  {
    num: "05",
    short: "Giải ngân",
    icon: "payments",
    title: "Tự động giải ngân & hoàn phần dư",
    evidence: "Lệnh chuyển khoản & bút toán sổ cái chỉ ghi thêm",
    outcome: "Số dư đang khoá của đợt về đúng 0 ₫",
    byRole: {
      BUYER: {
        yourTurn: false,
        action:
          "Hệ thống tự động hoàn phần tiền dư (nếu khối lượng thực giao thấp hơn mức khoá) về tài khoản của bạn.",
        protection:
          "Mọi khoản trừ hay hoàn đều tính theo công thức đã ký và có sao kê từng bút toán để đối chiếu.",
      },
      SELLER: {
        yourTurn: false,
        action:
          "Nhận tiền hàng ngay khi đợt hoàn tất mà không phải chờ hết cả hợp đồng dài nhiều tháng.",
        protection:
          "Tiền đã khoá sẵn từ trước nên không lo bên mua trì hoãn hay bùng thanh toán sau khi nhận hàng.",
      },
      INDEPENDENT: {
        yourTurn: false,
        action: "Không tự chuyển tiền thủ công; hệ thống thực thi theo phán quyết cuối.",
        protection:
          "Tiền chỉ dịch chuyển sau khi hết cửa sổ phản đối 2 ngày làm việc hoặc khi phán quyết lần 2 được chốt.",
      },
    },
  },
  {
    num: "06",
    short: "Tất toán & uy tín",
    icon: "gavel",
    title: "Đóng hợp đồng, bất khả kháng & uy tín",
    evidence: "Chuỗi nhật ký bằng chứng kiểm chứng được độc lập",
    outcome: "Hoàn cọc sạch về 0 ₫ và cập nhật uy tín công bằng",
    byRole: {
      BUYER: {
        yourTurn: false,
        action:
          "Nhận lại đủ tiền cọc sau đợt cuối; tải gói bằng chứng vùng trồng và sao kê hợp đồng khi cần kiểm toán.",
        protection:
          "Có quyền đề nghị chấm dứt theo thoả thuận, thay thế hợp đồng hoặc chấm dứt khi bên kia vi phạm đã có phán quyết.",
      },
      SELLER: {
        yourTurn: false,
        action:
          "Nhận lại cọc và ghi nhận lịch sử giao hàng uy tín; nếu gặp thiên tai thì khai bất khả kháng cho riêng đợt bị ảnh hưởng.",
        protection:
          "Cáo buộc một phía không bao giờ làm khoá uy tín; chỉ phán quyết cuối cùng mới ghi vào hồ sơ uy tín.",
      },
      INDEPENDENT: {
        yourTurn: true,
        action:
          "Trọng tài xét hồ sơ bất khả kháng hoặc hồ sơ vi phạm; nếu có phản đối thì một Trọng tài viên khác xét lại độc lập.",
        protection:
          "Hợp đồng chỉ được đóng sau khi đối soát tổng tiền đang khoá về đúng 0 ₫.",
      },
    },
  },
]

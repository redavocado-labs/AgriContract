import { parseApiError } from "@/shared/api/errors"
export { vietnamTime } from "@/shared/lib/vietnam-time"
import { capabilities } from "../api/capabilities"
import type { RemedyDecision } from "../api/remedy"
import type { Contract, ContractStatus, ParticipantRole } from "./contract"

export const breachReasonLabels: Record<string, string> = {
  NON_DELIVERY: "Không giao hàng",
  SHORTFALL: "Giao thiếu",
  LATE_DELIVERY: "Giao trễ hạn",
  QUALITY_BELOW_COMMITTED: "Chất lượng không đạt cam kết",
  SIDE_SELLING: "Bán hàng cam kết ra ngoài",
  PRODUCTION_SHOCK_NON_FM: "Sụt giảm sản lượng không thuộc bất khả kháng",
  FUNDING_FAILURE: "Không nạp tiền đợt đúng hạn",
  LATE_PAYMENT: "Thanh toán chậm hạn",
  FAILURE_TO_RECEIVE: "Không nhận hàng",
  WRONGFUL_REJECTION: "Từ chối hàng không có căn cứ",
  FORCE_MAJEURE: "Bất khả kháng",
  MUTUAL_EXIT: "Hai bên thoả thuận chấm dứt",
  ACTIVATION_FAILURE: "Khoá tiền cọc thất bại",
}

export function breachReasonLabel(code: string | null | undefined) {
  if (!code) return "Không có"
  return breachReasonLabels[code] ?? code
}

export const decisionSourceLabels: Record<
  RemedyDecision["decisionSource"],
  string
> = {
  SYSTEM: "Hệ thống tự kết luận (quá hạn)",
  ARBITRATOR: "Trọng tài viên",
  INSPECTOR_L1_5: "Giám định cấp 1.5",
  INSPECTOR_L2: "Giám định cấp 2",
  MUTUAL: "Hai bên thoả thuận",
}

const knownStatusLabels = {
  OFFERED: "Đã gửi đề nghị",
  NEGOTIATING: "Đang đàm phán",
  SIGNED: "Đã ký — chờ kích hoạt",
  ACTIVE: "Đang hiệu lực",
  SETTLED: "Đã tất toán",
  WITHDRAWN: "Đã rút đề nghị",
  TERMINATED: "Đã chấm dứt",
  SUPERSEDED: "Đã được thay thế",
  ACTIVATION_FAILED: "Kích hoạt thất bại",
  ACTIVATION_REFUND_PENDING: "Đang hoàn cọc",
  REPLACEMENT_PENDING: "Đang thay thế",
  SUPERSEDE_REFUND_PENDING: "Đang hoàn tiền để thay thế",
} satisfies Record<ContractStatus, string>
export const statusLabels: Record<string, string> = knownStatusLabels
// Values the contract-service ContractStatus enum accepts as a list filter today.
export const filterStatuses = [
  "OFFERED",
  "NEGOTIATING",
  "SIGNED",
  "ACTIVE",
  "REPLACEMENT_PENDING",
  "SUPERSEDE_REFUND_PENDING",
  "SETTLED",
  "TERMINATED",
  "WITHDRAWN",
  "SUPERSEDED",
  "ACTIVATION_REFUND_PENDING",
  "ACTIVATION_FAILED",
] as const satisfies readonly ContractStatus[]
export const filterStatusOptions = filterStatuses.map((value) => ({
  value,
  label: knownStatusLabels[value],
}))
export const PRE_SIGNATURE = ["OFFERED", "NEGOTIATING"]
export function participantRole(
  contract: Contract,
  userId: string,
  roles: readonly string[]
): ParticipantRole | null {
  if (contract.buyerId === userId && roles.includes("BUYER")) return "BUYER"
  if (contract.sellerId === userId && roles.includes("SELLER")) return "SELLER"
  return null
}
/**
 * Terms can be revised until the first signature. While the server does not
 * send `signedBy` yet, it answers CONTRACT_TERMS_FROZEN instead.
 */
export function canNegotiate(contract: Contract, verified: boolean) {
  if (contract.signedBy?.length) return false
  return (
    capabilities.negotiate.enabled &&
    verified &&
    contract.generation === "coffee" &&
    PRE_SIGNATURE.includes(contract.status)
  )
}
/** Withdraw before the second signature; legacy rows included (issue 233). */
export function canWithdraw(contract: Contract, verified: boolean) {
  return (
    capabilities.withdraw.enabled &&
    verified &&
    PRE_SIGNATURE.includes(contract.status)
  )
}
export function activationMessage(status: string) {
  switch (status) {
    case "SIGNED":
      return "Đã ký hai bên — chờ xử lý và khóa tiền cọc. Hợp đồng chưa được kích hoạt."
    case "ACTIVE":
      return "Hợp đồng đang có hiệu lực."
    case "ACTIVATION_FAILED":
      return "Kích hoạt thất bại. Liên hệ bộ phận vận hành để được hỗ trợ."
    case "ACTIVATION_REFUND_PENDING":
      return "Đang hoàn tiền cọc cho hai bên."
    case "OFFERED":
    case "NEGOTIATING":
      return "Hợp đồng chưa có hiệu lực. Điều khoản sửa được tới khi có chữ ký đầu tiên; cần đủ hai chữ ký để chuyển sang Đã ký."
    case "WITHDRAWN":
      return "Đề nghị đã được rút trước khi đủ hai chữ ký. Không bên nào bị phạt."
    default:
      return (
        "Trạng thái hợp đồng: " + (statusLabels[status] ?? "Chưa nhận biết")
      )
  }
}
export function documentMessage(status?: string) {
  if (status === "READY") return "PDF cuối đã sẵn sàng"
  if (status === "PENDING") return "PDF cuối đang được tạo"
  if (status === "FAILED") return "Tạo PDF cuối chưa thành công"
  return "Chưa thể xác định trạng thái PDF cuối"
}
export const canDownloadDocument = (status?: string) => status === "READY"
export function pollInterval(
  status: string | undefined,
  startedAt: number,
  now: number,
  error: boolean
) {
  return status === "SIGNED" && !error && now - startedAt < 120_000
    ? 5_000
    : false
}
export function decimalMoney(value: unknown): string | null {
  if (typeof value === "string" && /^\d+(\.\d{1,2})?$/.test(value)) return value
  // Legacy JSON numbers cannot recover lost fractional precision. Fail closed for unsafe amounts.
  if (typeof value === "number" && Number.isSafeInteger(value) && value >= 0)
    return String(value)
  return null
}
const errorMessages: Record<string, string> = {
  CONTRACT_TERMS_FROZEN:
    "Điều khoản đã khóa sau chữ ký đầu tiên. Vui lòng tải lại hợp đồng.",
  CONTRACT_NOT_NEGOTIABLE: "Trạng thái hợp đồng không cho phép sửa điều khoản.",
  CONTRACT_NOT_WITHDRAWABLE:
    "Không thể rút đề nghị: hợp đồng đã đủ hai chữ ký hoặc đã kết thúc.",
  PRESENTED_CONTENT_STALE:
    "Nội dung bạn đang xem đã cũ. Tải lại hợp đồng rồi thao tác lại.",
  RESERVED_QUANTITY_MISMATCH:
    "Tổng khối lượng các đợt khác số lượng đã giữ hàng. Hai bên cần sửa lịch giao trước khi ký.",
  DELIVERY_SCHEDULE_TOO_SOON:
    "Có đợt giao quá sát ngày để kịp khoá tiền. Hai bên sửa lịch giao rồi ký lại.",
  CONTRACT_TERMINATING:
    "Hợp đồng đang chấm dứt và chờ tiền về. Không thể thực hiện thao tác khác.",
  MILESTONE_DELIVERY_IN_PROGRESS:
    "Đang có đợt giao hàng dở dang hoặc đang chờ khoá tiền. Chỉ chấm dứt được sau khi đợt đó tất toán.",
  MUTUAL_TERMINATION_PROPOSAL_CONFLICT:
    "Đề nghị chấm dứt theo thoả thuận đã thay đổi hoặc hết hạn. Vui lòng tải lại hợp đồng.",
  MUTUAL_TERMINATION_PROPOSAL_LIMIT:
    "Bạn đã dùng hết 3 lần đề nghị chấm dứt theo thoả thuận cho hợp đồng này.",
  TERMINATION_RIGHT_EXPIRED:
    "Đã quá thời hạn 3 ngày làm việc để chấm dứt hợp đồng theo quyết định vi phạm này.",
  TERMINATION_RIGHT_BLOCKED:
    "Bạn đang có vi phạm chưa xử lý hoặc đang trong hạn khắc phục nên chưa thể chấm dứt do lỗi bên kia.",
  TERMINATION_BASIS_INVALID:
    "Quyết định quy lỗi không còn hợp lệ để chấm dứt hợp đồng.",
  CONTRACT_NOT_ACTIVE:
    "Chỉ xem được thông tin liên lạc của bên kia khi hợp đồng đang có hiệu lực.",
  DISPUTE_EXIT_NOT_ALLOWED: "Giai đoạn hiện tại đã đóng thao tác kết thúc tranh chấp.",
  SETTLEMENT_PROPOSAL_CONFLICT: "Đề xuất đã thay đổi hoặc không còn khả dụng. Vui lòng tải lại.",
  BREACH_CASE_ACTION_NOT_ALLOWED: "Hồ sơ hiện tại không cho phép thao tác này. Tải lại để kiểm tra trạng thái và hạn phản đối.",
  LEVEL2_NOT_AVAILABLE:
    "Hợp đồng này không có tổ chức giám định cấp 2 hoặc quyết định này chỉ hỗ trợ giám định lại cấp 1.5.",
  LEVEL2_ORG_NOT_ALLOWED:
    "Tổ chức giám định cấp 2 không còn nằm trong danh sách hoạt động.",
  OTP_CHALLENGE_NOT_FOUND: "Không tìm thấy yêu cầu OTP. Vui lòng gửi mã mới.",
  OTP_CONTRACT_MISMATCH: "Mã OTP thuộc yêu cầu khác. Vui lòng gửi mã mới.",
  OTP_LOCKED: "Đã hết số lần thử. Vui lòng gửi mã mới.",
  BREACH_CASE_NOT_FOUND: "Không tìm thấy hồ sơ tranh chấp này.",
  MILESTONE_NOT_FOUND: "Không tìm thấy đợt giao này.",
  EVIDENCE_NOT_FOUND: "Không tìm thấy tệp bằng chứng này.",
  REMEDY_RETRY_NOT_ALLOWED: "Trạng thái hợp đồng hiện tại không cho phép gửi lại lệnh tiền.",
  MILESTONE_FUNDING_NOT_RETRYABLE:
    "Đợt giao không còn ở trạng thái khoá tiền thất bại hoặc hợp đồng không còn hiệu lực.",
  MILESTONE_ACTION_NOT_ALLOWED:
    "Đợt giao đã chuyển sang bước khác hoặc đã hết hạn thao tác. Tải lại để xem trạng thái mới.",
  WEIGH_CORRECTION_CLOSED:
    "Đã hết thời gian sửa số cân, hoặc bên mua đã ghi nhận cân nhận hàng.",
  EVIDENCE_NOT_READY:
    "Ảnh đang được kiểm tra an toàn. Vui lòng chờ vài giây rồi gửi lại.",
  EVIDENCE_REJECTED:
    "Ảnh không qua được bước kiểm tra an toàn. Vui lòng tải ảnh khác.",
  EVIDENCE_NOT_UPLOADED:
    "Ảnh chưa được tải lên cho đúng đợt giao này. Vui lòng tải lại ảnh.",
  EVIDENCE_FILE_REUSED:
    "Ảnh cân và phiếu giao hàng phải là hai tệp khác nhau.",
  FILE_TOO_LARGE: "Tệp vượt quá 10 MB. Vui lòng chọn tệp nhỏ hơn.",
  CONSENT_CONTENT_MISMATCH:
    "Số liệu vừa thay đổi so với nội dung bạn xác nhận. Tải lại rồi xác nhận lại.",
  INSPECTION_REPORT_PENDING:
    "Chưa có báo cáo giám định được xác nhận cho đợt này.",
  FORCE_MAJEURE_CLAIM_LIMIT: "Đợt này đã hết lượt khai bất khả kháng.",
  SAME_ARBITRATOR: "Hồ sơ bị phản đối phải do Trọng tài khác xét lại.",
  SAME_ARBITRATOR_NOT_ALLOWED:
    "Hồ sơ bị phản đối phải do Trọng tài khác xét lại.",
  FORCE_MAJEURE_PENDING: "Đợt đang có yêu cầu bất khả kháng chờ xét.",
  RESOLUTION_MISMATCH:
    "Kết quả gửi lên khác kết quả hệ thống đã tính. Tải lại hồ sơ rồi duyệt lại.",
  VALIDATION_ERROR: "Dữ liệu chưa hợp lệ. Vui lòng kiểm tra lại các trường.",
  VALIDATION_FAILED: "Dữ liệu chưa hợp lệ. Vui lòng kiểm tra lại các trường.",
  PRESENTED_CONTENT_HASH_MISMATCH:
    "Điều khoản vừa thay đổi. Tải lại và đọc lại trước khi ký.",
  OTP_TERMS_CHANGED:
    "Điều khoản đã thay đổi. Mã OTP cũ không còn sử dụng được.",
  CONSENT_STATEMENT_OUTDATED:
    "Cam kết đã có phiên bản mới. Vui lòng tải lại trước khi tiếp tục.",
  STEP_UP_REQUIRED: "Bạn cần đăng nhập lại để xác nhận thao tác này.",
  SIGNER_NOT_VERIFIED: "Hồ sơ chưa được xác minh nên chưa thể ký.",
  SIGNER_AUTHORIZATION_EXPIRED: "Ủy quyền đại diện đã hết hạn.",
  SIGNER_LOCKED: "Tài khoản ký đang bị khóa.",
  SIGNER_RECOVERY_PENDING:
    "Tài khoản đang trong thời gian khôi phục nên chưa thể ký hợp đồng.",
  SIGNER_EMAIL_MISSING: "Tài khoản chưa có email nhận OTP.",
  EMAIL_NOT_VERIFIED: "Bạn cần xác minh email trước khi gửi đề nghị hợp đồng.",
  SIGNER_PROFILE_NOT_FOUND: "Chưa tìm thấy hồ sơ người ký.",
  OTP_ALREADY_USED: "Mã OTP đã được sử dụng. Tải lại trạng thái trước khi tiếp tục.",
  OTP_INVALID: "Mã OTP không đúng. Vui lòng kiểm tra lại email.",
  OTP_EXPIRED: "Mã OTP đã hết hạn. Vui lòng gửi mã mới.",
  OTP_ATTEMPTS_EXHAUSTED: "Đã hết số lần thử. Vui lòng gửi mã mới.",
  OTP_CHALLENGE_NOT_ACTIVE: "Mã OTP không còn hiệu lực. Vui lòng gửi mã mới.",
  OTP_RESEND_TOO_SOON: "Chưa đến thời gian gửi lại mã. Vui lòng chờ.",
  OTP_RESEND_LIMIT_REACHED: "Đã đạt giới hạn gửi mã. Vui lòng thử lại sau.",
  CONTRACT_ALREADY_SIGNED_BY_ACTOR:
    "Bạn đã ký hợp đồng này. Vui lòng tải lại trạng thái.",
  CONTRACT_NOT_SIGNABLE: "Trạng thái hợp đồng không cho phép ký.",
  CONTRACT_HAS_NO_COFFEE_TERMS:
    "Hợp đồng cũ chỉ được xem, không hỗ trợ ký theo quy trình cà phê.",
  COUNTERPARTY_NOT_ELIGIBLE: "Bên còn lại hiện chưa đủ điều kiện ký.",
  IDEMPOTENCY_KEY_REUSED:
    "Yêu cầu xung đột với thao tác trước. Tải lại trạng thái trước khi tiếp tục.",
  OTP_EMAIL_FAILED: "Không gửi được email OTP. Vui lòng thử lại.",
  OTP_EMAIL_TIMEOUT:
    "Gửi email OTP quá thời gian chờ. Vui lòng kiểm tra trước khi gửi lại.",
  NOTIFICATION_UNREACHABLE: "Dịch vụ email chưa sẵn sàng.",
  LISTING_VERSION_MISMATCH:
    "Nguồn hàng đã thay đổi. Tải lại dữ liệu trước khi tạo hợp đồng.",
  INSUFFICIENT_LISTING_QUANTITY:
    "Số lượng hiện không đáp ứng đơn hàng. Vui lòng tải lại nguồn hàng.",
}
export function contractError(error: unknown) {
  const { status, code, message } = parseApiError(error)
  if (code === "BREACH_REPORT_TOO_EARLY" && message.trim()) {
    return message.trim()
  }
  if (code && errorMessages[code]) return errorMessages[code]
  if (status === 401) return "Phiên đăng nhập cần được xác thực lại."
  if (status === 403)
    return "Bạn không có quyền thực hiện thao tác với hợp đồng này."
  if (status === 404)
    return "Không tìm thấy hợp đồng hoặc tài nguyên được yêu cầu."
  if (status === 409)
    return "Dữ liệu đã xung đột. Tải lại hợp đồng; không tự gửi lại thao tác."
  if (status === 400 || status === 422)
    return "Dữ liệu chưa hợp lệ. Vui lòng kiểm tra các điều khoản."
  if (status && status >= 500)
    return "Dịch vụ đang gặp lỗi. Vui lòng thử tải lại sau."
  if (
    error instanceof Error &&
    !status &&
    error.name !== "AxiosError" &&
    error.name !== "ZodError"
  )
    return error.message
  return "Không thể tải dữ liệu hợp đồng. Kiểm tra kết nối và thử lại."
}

/** Preserves server date/reason messages (e.g. 409 "Chưa tới hạn giao, báo được từ 05/12"). */
export function breachActionError(error: unknown) {
  const { status, code, message } = parseApiError(error)
  if (code && errorMessages[code]) return errorMessages[code]
  if ((status === 409 || status === 400) && message.trim()) {
    return message.trim()
  }
  return contractError(error)
}

/** issue 243: displays the server's 409 message directly (e.g. "đợt X đang giao") unless a known OTP/idempotency code applies. */
export function replacementConflictError(
  error: unknown,
  preserveMappedCode?: (code: string) => boolean
) {
  const { status, code, message } = parseApiError(error)
  if (preserveMappedCode?.(code) && errorMessages[code]) {
    return errorMessages[code]
  }
  if (status === 409 && message.trim()) {
    return message.trim()
  }
  return contractError(error)
}

/** The other party's name, or a short code while the server has no name for it. */
export function counterpartyName(contract: Contract, role: "BUYER" | "SELLER") {
  return role === "BUYER"
    ? (contract.sellerName ?? `Bên bán ${contract.sellerId.slice(0, 8)}`)
    : (contract.buyerName ?? `Bên mua ${contract.buyerId.slice(0, 8)}`)
}

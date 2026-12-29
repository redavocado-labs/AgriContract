import type { Contract } from "../types/contract"

export interface ContractAvailableActions {
  canNegotiate: boolean
  canSign: boolean
  canWithdraw: boolean
  canViewEvidence: boolean
  nextStep:
    | {
        tone: "action" | "warn"
        heading: string
        detail: string
        cta: string
        href?: string
      }
    | null
}

/**
 * Single source of truth for contract-level viewer actions (rule R-07).
 * When the backend returns `availableActions` / `nextStep`, only this body changes.
 */
export function getContractAvailableActions(
  contract: Contract,
  roles: readonly string[]
): ContractAvailableActions {
  const isParty = roles.includes("BUYER") || roles.includes("SELLER")
  const inNegotiation =
    contract.status === "OFFERED" || contract.status === "NEGOTIATING"

  let nextStep: ContractAvailableActions["nextStep"] = null
  if (inNegotiation && isParty) {
    nextStep = {
      tone: "action",
      heading: "Hợp đồng đang ở giai đoạn đàm phán và ký",
      detail: "Kiểm tra điều khoản, mã vân tay nội dung và xác nhận ký bằng OTP.",
      cta: "Tới khu vực ký",
      href: "#signing-panel",
    }
  } else if (contract.status === "SIGNED") {
    nextStep = {
      tone: "warn",
      heading: "Đã đủ 2 chữ ký — đang chờ khoá cọc kích hoạt",
      detail: "Hệ thống đang khoá tiền cọc ký quỹ; hợp đồng sẽ tự chuyển sang Đang thực hiện sau khi khoá thành công.",
      cta: "Tải lại trạng thái",
    }
  } else if (contract.status === "ACTIVATION_FAILED") {
    nextStep = {
      tone: "warn",
      heading: "Kích hoạt hợp đồng thất bại",
      detail: "Khoá cọc chưa thành công. Liên hệ hỗ trợ vận hành để thử khoá lại hoặc xử lý theo quy định.",
      cta: "Xem chi tiết",
    }
  }

  return {
    canNegotiate: inNegotiation && isParty && !contract.signedBy?.length,
    canSign: inNegotiation && isParty,
    canWithdraw: inNegotiation && isParty,
    canViewEvidence: isParty,
    nextStep,
  }
}

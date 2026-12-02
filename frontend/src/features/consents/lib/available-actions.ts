import type { ConsentState } from "../api/consents"

export interface ConsentAvailableActions {
  canToggle: boolean
  lockedReason: string | null
}

export function getConsentAvailableActions(
  item: Pick<ConsentState, "code" | "granted">,
  roles: string[]
): ConsentAvailableActions {
  const isParty = roles.includes("BUYER") || roles.includes("SELLER")
  if (!isParty) {
    return {
      canToggle: false,
      lockedReason: "Chỉ tài khoản bên mua hoặc bên bán mới quản lý mục đồng ý này.",
    }
  }

  if (item.code === "TERMS_OF_USE" && item.granted) {
    return {
      canToggle: false,
      lockedReason:
        "Điều khoản sử dụng luôn có hiệu lực trong suốt thời gian tài khoản hoạt động.",
    }
  }

  return {
    canToggle: true,
    lockedReason: null,
  }
}

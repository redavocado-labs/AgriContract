export const PROVINCES = [
  { value: "DAK_LAK", label: "Đắk Lắk" },
  { value: "LAM_DONG", label: "Lâm Đồng" },
  { value: "GIA_LAI", label: "Gia Lai" },
  { value: "SON_LA", label: "Sơn La" },
  { value: "DIEN_BIEN", label: "Điện Biên" },
  { value: "QUANG_TRI", label: "Quảng Trị" },
  { value: "DONG_NAI", label: "Đồng Nai" },
  { value: "HO_CHI_MINH", label: "TP. Hồ Chí Minh" },
  { value: "HA_NOI", label: "Hà Nội" },
  { value: "HAI_PHONG", label: "Hải Phòng" },
  { value: "DA_NANG", label: "Đà Nẵng" },
  { value: "CAN_THO", label: "Cần Thơ" },
  { value: "HUE", label: "Huế" },
  { value: "AN_GIANG", label: "An Giang" },
  { value: "BAC_NINH", label: "Bắc Ninh" },
  { value: "CA_MAU", label: "Cà Mau" },
  { value: "CAO_BANG", label: "Cao Bằng" },
  { value: "DONG_THAP", label: "Đồng Tháp" },
  { value: "HA_TINH", label: "Hà Tĩnh" },
  { value: "HUNG_YEN", label: "Hưng Yên" },
  { value: "KHANH_HOA", label: "Khánh Hòa" },
  { value: "LAI_CHAU", label: "Lai Châu" },
  { value: "LANG_SON", label: "Lạng Sơn" },
  { value: "LAO_CAI", label: "Lào Cai" },
  { value: "NGHE_AN", label: "Nghệ An" },
  { value: "NINH_BINH", label: "Ninh Bình" },
  { value: "PHU_THO", label: "Phú Thọ" },
  { value: "QUANG_NGAI", label: "Quảng Ngãi" },
  { value: "QUANG_NINH", label: "Quảng Ninh" },
  { value: "TAY_NINH", label: "Tây Ninh" },
  { value: "THAI_NGUYEN", label: "Thái Nguyên" },
  { value: "THANH_HOA", label: "Thanh Hóa" },
  { value: "TUYEN_QUANG", label: "Tuyên Quang" },
  { value: "VINH_LONG", label: "Vĩnh Long" },
] as const

export type ProvinceCode = (typeof PROVINCES)[number]["value"]

export const PROVINCE_LABELS: Record<string, string> = Object.fromEntries(
  PROVINCES.map((p) => [p.value, p.label])
)

export function declaredProvinceLabel(code: string | null | undefined): string {
  if (!code) return "Chưa khai báo"
  return PROVINCE_LABELS[code] ?? code
}

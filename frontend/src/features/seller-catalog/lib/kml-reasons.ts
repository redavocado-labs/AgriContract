const FALLBACK_KML_REASON =
  "Chưa đọc được ranh giới của lô này. Vui lòng kiểm tra lại trong tệp KML."

/** product-service answers KML problems in English; sellers read them in Vietnamese (C-06). */
const KML_REASONS: ReadonlyArray<readonly [RegExp, string]> = [
  [/^PLOT_LABEL_EXISTS$/, "Bạn đã có lô đất mang tên hộ này."],
  [
    /^Household label appears more than once/,
    "Tên hộ bị trùng trong cùng một tệp.",
  ],
  [/^Household label is longer than/, "Tên hộ quá dài. Vui lòng rút gọn."],
  [/^Placemark has no <name>/, "Lô chưa có tên hộ."],
  [
    /^Placemark must contain exactly one|is not supported; use one Point or Polygon$/,
    "Mỗi lô chỉ được có đúng một điểm hoặc một đường ranh giới khép kín.",
  ],
  [
    /^Point placemark needs its area|^A point plot needs a positive|^ExtendedData .* (is empty|is not a number)/,
    "Lô khai bằng điểm phải ghi diện tích (ha) là số lớn hơn 0.",
  ],
  [
    /^A plot over 4 ha must be declared/,
    "Lô trên 4 ha phải khai bằng đường ranh giới, không dùng điểm.",
  ],
  [/^Invalid polygon/, "Đường ranh giới không hợp lệ, có thể bị tự cắt nhau."],
  [
    /^A polygon ring (needs at least|must be closed)/,
    "Đường ranh giới chưa khép kín hoặc có quá ít điểm.",
  ],
  [/^Polygon area rounds to 0/, "Diện tích lô quá nhỏ."],
  [
    /^Polygon area .* is above/,
    "Diện tích lô quá lớn so với một hộ. Vui lòng kiểm tra lại toạ độ.",
  ],
  [
    /is outside Viet Nam/,
    "Toạ độ nằm ngoài Việt Nam. Kiểm tra lại thứ tự kinh độ, vĩ độ.",
  ],
  [
    /^Bad coordinate|^Missing <coordinates>|^Each coordinate needs|^A Point must have exactly one/,
    "Toạ độ của lô bị thiếu hoặc sai định dạng.",
  ],
]

export function kmlReasonLabel(reason: string): string {
  const raw = reason.trim()
  return KML_REASONS.find(([pattern]) => pattern.test(raw))?.[1] ?? FALLBACK_KML_REASON
}

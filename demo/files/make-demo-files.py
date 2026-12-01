#!/usr/bin/env python3
"""Writes every file a presenter uploads during the demo, into the folder of this script (AgriContract/demo/files).
   python3 demo/files/make-demo-files.py

All people, companies and document numbers are invented. Every page and card carries a "DỮ LIỆU DEMO" watermark
and the ID cards use a plain made-up layout (no national emblem, no real card design): they only stand in for
the scans a real user would upload, they are not usable as documents."""
import pathlib
import subprocess
from PIL import Image, ImageDraw, ImageFont

OUT = pathlib.Path(__file__).resolve().parent
MARK = "DỮ LIỆU DEMO – KHÔNG CÓ GIÁ TRỊ"
_FONT = subprocess.run(["fc-match", "-f", "%{file}", "sans:lang=vi"], capture_output=True, text=True).stdout
_BOLD = subprocess.run(["fc-match", "-f", "%{file}", "sans:bold:lang=vi"], capture_output=True, text=True).stdout


def font(size, bold=False):
    return ImageFont.truetype(_BOLD if bold else _FONT, size)


def watermark(im, size=80, angle=35, alpha=55):
    import math
    rad = math.radians(angle)
    # widest text whose rotated box still fits inside the image
    room = min(im.width / math.cos(rad), im.height / math.sin(rad)) * 0.85
    size = min(size, int(size * room / ImageDraw.Draw(im).textlength(MARK, font=font(size, True))))
    layer = Image.new("RGBA", (int(room) + 40, size * 2), (0, 0, 0, 0))
    ImageDraw.Draw(layer).text((20, size // 3), MARK, font=font(size, True), fill=(200, 30, 30, alpha))
    layer = layer.rotate(angle, expand=True)
    im.paste(layer, ((im.width - layer.width) // 2, (im.height - layer.height) // 2), layer)


def save(im, rel):
    path = OUT / rel
    path.parent.mkdir(parents=True, exist_ok=True)
    im.convert("RGB").save(path, **({"resolution": 150} if path.suffix == ".pdf" else {"quality": 90}))


# ---------------------------------------------------------------- A4 paperwork

def a4(rel, header, title, ref, rows, footer=None, stamp=None):
    im = Image.new("RGBA", (1240, 1754), "white")
    d = ImageDraw.Draw(im)
    y = 80
    for line in header:
        w = d.textlength(line, font=font(26, True))
        d.text(((1240 - w) / 2, y), line, font=font(26, True), fill="black")
        y += 40
    y += 40
    w = d.textlength(title, font=font(44, True))
    d.text(((1240 - w) / 2, y), title, font=font(44, True), fill="black")
    y += 70
    w = d.textlength(f"Số: {ref}", font=font(26))
    d.text(((1240 - w) / 2, y), f"Số: {ref}", font=font(26), fill="#333")
    y += 80
    for key, value in rows:
        d.text((100, y), key, font=font(26), fill="#555")
        lines = value.split("\n")
        for i, line in enumerate(lines):
            d.text((480, y + i * 38), line, font=font(26), fill="black")
        y += max(1, len(lines)) * 38 + 22
        d.line((100, y - 12, 1140, y - 12), fill="#ddd")
    if footer:
        y += 30
        for line in footer:
            d.text((100, y), line, font=font(24), fill="#222")
            y += 36
    if stamp:
        d.ellipse((800, 1380, 1040, 1620), outline=(190, 20, 20), width=6)
        for i, line in enumerate(stamp):
            w = d.textlength(line, font=font(20, True))
            d.text((920 - w / 2, 1460 + i * 30), line, font=font(20, True), fill=(190, 20, 20))
    d.text((100, 1680), "AgriContract – tài liệu demo đồ án, mọi tên và số hiệu đều là giả định", font=font(20), fill="#888")
    watermark(im)
    save(im, rel)


NATION = ["CỘNG HOÀ XÃ HỘI CHỦ NGHĨA VIỆT NAM", "Độc lập – Tự do – Hạnh phúc"]


def business_license(rel, issuer, kind, ref, rows):
    a4(rel, [issuer, "PHÒNG ĐĂNG KÝ KINH DOANH (MẪU DEMO)"] + NATION, kind, ref, rows,
       stamp=["MẪU DEMO", "ĐĂNG KÝ", "KINH DOANH"])


def authorization(rel, ref, org, principal, agent, scope, valid_until):
    a4(rel, NATION, "GIẤY UỶ QUYỀN", ref, [
        ("Bên uỷ quyền", f"{principal[0]}\n{principal[1]} của {org}"),
        ("Số định danh", principal[2]),
        ("Bên được uỷ quyền", f"{agent[0]}\n{agent[1]}"),
        ("Số định danh", agent[2]),
        ("Phạm vi uỷ quyền", scope),
        ("Thời hạn", f"Từ ngày ký đến hết ngày {valid_until}"),
    ], footer=["Bên được uỷ quyền chịu trách nhiệm trong phạm vi uỷ quyền nêu trên.",
               "", "BÊN UỶ QUYỀN                                   BÊN ĐƯỢC UỶ QUYỀN",
               "(ký, ghi rõ họ tên)                                (ký, ghi rõ họ tên)"],
       stamp=["MẪU DEMO", org.split(" ")[0].upper(), "ĐÃ KÝ"])


# ---------------------------------------------------------------- ID card (made-up layout)

def id_card(prefix, person):
    name, number, dob, sex, hometown, residence, issued, expires = person
    for side in ("mat-truoc", "mat-sau"):
        im = Image.new("RGBA", (1012, 638), (232, 240, 248))
        d = ImageDraw.Draw(im)
        d.rounded_rectangle((6, 6, 1005, 631), radius=36, outline=(90, 120, 160), width=4)
        d.rectangle((6, 6, 1005, 96), fill=(60, 95, 140))
        d.text((40, 28), "THẺ CĂN CƯỚC – MẪU GIẢ LẬP DÙNG CHO DEMO", font=font(32, True), fill="white")
        if side == "mat-truoc":
            d.rounded_rectangle((40, 130, 290, 440), radius=12, fill=(205, 215, 228))
            d.ellipse((115, 170, 215, 270), fill=(150, 165, 185))
            d.pieslice((75, 280, 255, 470), 180, 360, fill=(150, 165, 185))
            rows = [("Số định danh", number), ("Họ và tên", name.upper()), ("Ngày sinh", dob),
                    ("Giới tính", sex), ("Quê quán", hometown), ("Nơi thường trú", residence)]
            y = 125
            for key, value in rows:
                d.text((320, y), key, font=font(22), fill="#445")
                d.text((320, y + 26), value, font=font(28, True), fill="black")
                y += 76
        else:
            d.text((40, 140), f"Ngày cấp: {issued}", font=font(28), fill="black")
            d.text((40, 190), f"Có giá trị đến: {expires}", font=font(28), fill="black")
            d.text((40, 240), "Nơi cấp: Cơ quan cấp giả lập (DEMO)", font=font(28), fill="black")
            d.rectangle((40, 330, 970, 360), fill=(40, 40, 40))
            d.text((40, 400), f"DEMO<<{number}<<<<<<<<<<<<<<<<", font=font(30), fill="#333")
            d.text((40, 450), f"{name.upper().replace(' ', '<')}<<<<<<<<<<<<", font=font(30), fill="#333")
        watermark(im, size=62, angle=20, alpha=80)
        save(im, f"{prefix}-{side}.jpg")


# ---------------------------------------------------------------- photos and slips

def photo(rel, title, lines, scene="garden"):
    """A drawn illustration (not a photo) with a caption bar, enough to stand in for a phone picture."""
    import random
    rnd = random.Random(rel)
    im = Image.new("RGBA", (1600, 1200), (255, 255, 255))
    d = ImageDraw.Draw(im)
    for y in range(0, 420):  # sky
        c = int(170 + 60 * y / 420)
        d.line((0, y, 1600, y), fill=(120, c, 235) if scene in ("garden", "border") else (c - 20, c - 25, c - 40))
    if scene in ("garden", "border"):
        d.rectangle((0, 420, 1600, 980), fill=(150, 105, 70))  # red basalt soil
        if scene == "border":
            for _ in range(70):  # forest edge on the horizon
                x = rnd.randint(-40, 1640)
                h = rnd.randint(120, 260)
                d.ellipse((x - 70, 420 - h, x + 70, 440), fill=(35, rnd.randint(70, 100), 40))
            for i, x in enumerate((300, 700, 1100, 1450)):
                d.rectangle((x, 640, x + 22, 800), fill=(235, 235, 225))
                d.text((x - 10, 600), f"M{i + 1}", font=font(30, True), fill="white")
        for row in range(6):  # rows of coffee bushes, smaller towards the horizon
            y = 440 + row * row * 16 + row * 40
            r = 22 + row * 14
            for x in range(-r, 1600 + r, int(r * 2.3)):
                x += rnd.randint(-6, 6) + (row % 2) * r
                d.ellipse((x - r, y - r, x + r, y + r), fill=(40, 110 + rnd.randint(-15, 15), 45))
                for _ in range(row + 2):
                    cx, cy = x + rnd.randint(-r // 2, r // 2), y + rnd.randint(-r // 2, r // 2)
                    d.ellipse((cx - 4 - row, cy - 4 - row, cx + 4 + row, cy + 4 + row), fill=(190, 30, 30))
    elif scene == "beans":
        d.rectangle((0, 0, 1600, 980), fill=(215, 200, 170))
        for _ in range(2600):
            x, y = rnd.randint(0, 1600), rnd.randint(0, 980)
            w, h = rnd.randint(18, 26), rnd.randint(13, 18)
            d.ellipse((x, y, x + w, y + h), fill=(150 + rnd.randint(-20, 20), 140 + rnd.randint(-20, 15), 95))
            d.line((x + 4, y + h // 2, x + w - 4, y + h // 2), fill=(110, 95, 60), width=2)
    elif scene in ("sacks", "flood"):
        d.rectangle((0, 420, 1600, 980), fill=(120, 120, 115))  # warehouse floor
        for row in range(3):
            for col in range(8):
                x, y = 80 + col * 185 + (row % 2) * 90, 760 - row * 150
                d.rounded_rectangle((x, y, x + 170, y + 140), radius=40, fill=(190, 160, 110), outline=(120, 95, 60), width=4)
                d.line((x + 20, y + 70, x + 150, y + 70), fill=(150, 120, 80), width=3)
        if scene == "sacks":
            d.polygon([(700, 900), (760, 860), (830, 905), (790, 960), (720, 950)], fill=(60, 45, 30))
            for _ in range(150):
                x, y = rnd.randint(650, 900), rnd.randint(930, 980)
                d.ellipse((x, y, x + 14, y + 10), fill=(140, 125, 85))
        else:
            water = Image.new("RGBA", (1600, 980), (0, 0, 0, 0))
            ImageDraw.Draw(water).rectangle((0, 700, 1600, 980), fill=(110, 95, 70, 200))
            im.alpha_composite(water)
            for y in range(720, 980, 30):
                d.arc((rnd.randint(0, 1500), y, 1600, y + 40), 200, 340, fill=(150, 135, 110), width=3)
    d.rectangle((0, 980, 1600, 1200), fill=(20, 20, 20))
    d.text((40, 1000), title, font=font(44, True), fill="white")
    for i, line in enumerate(lines):
        d.text((40, 1065 + i * 42), line, font=font(30), fill="#eee")
    d.text((1180, 1150), "Ảnh minh hoạ (vẽ)", font=font(24), fill="#aaa")
    watermark(im)
    save(im, rel)


def weigh_slip(rel, side, ref, weight, bags, plate, extra=()):
    a4(rel, ["TRẠM CÂN XE 60 TẤN EA TU (MẪU DEMO)", "Thôn 4, xã Ea Tu, TP. Buôn Ma Thuột, Đắk Lắk"],
       f"PHIẾU CÂN – {side}", ref, [
           ("Hàng hoá", "Cà phê nhân Robusta, sàng 16, đóng bao đay 60 kg"),
           ("Biển số xe", plate),
           ("Khối lượng cả xe", f"{weight + 9_450:,} kg".replace(",", ".")),
           ("Khối lượng xe", "9.450 kg"),
           ("Khối lượng tịnh", f"{weight:,} kg".replace(",", ".")),
           ("Số bao", f"{bags} bao"),
           *extra,
       ], footer=["NHÂN VIÊN CÂN                                     ĐẠI DIỆN CHỦ HÀNG"],
       stamp=["MẪU DEMO", "TRẠM CÂN", "EA TU"])


def kml(rel, marks):
    body = "".join(f'<Placemark><name>{n}</name><ExtendedData><Data name="area_ha"><value>{a}</value></Data>'
                   f'</ExtendedData>{g}</Placemark>\n' for n, a, g in marks)
    path = OUT / rel
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text('<?xml version="1.0" encoding="UTF-8"?>\n<kml xmlns="http://www.opengis.net/kml/2.2"><Document>\n'
                    f'{body}</Document></kml>\n', encoding="utf-8")


def square(lon, lat, s=0.0006):
    pts = [(lon, lat), (lon + s, lat), (lon + s, lat + s), (lon, lat + s), (lon, lat)]
    return ("<Polygon><outerBoundaryIs><LinearRing><coordinates>" +
            " ".join(f"{x:.6f},{y:.6f},0" for x, y in pts) + "</coordinates></LinearRing></outerBoundaryIs></Polygon>")


def point(lon, lat):
    return f"<Point><coordinates>{lon},{lat},0</coordinates></Point>"


# ================================================================ 1. KYC – new accounts registered live (BF-01)

NEW_SELLER = "HTX Nông nghiệp Cà phê Krông Pắc"
business_license("1-dang-ky-tai-khoan/seller-moi/giay-chung-nhan-dang-ky-htx.pdf", "SỞ TÀI CHÍNH TỈNH ĐẮK LẮK",
                 "GIẤY CHỨNG NHẬN ĐĂNG KÝ HỢP TÁC XÃ", "DEMO-HTX-40-07-000123", [
                     ("Tên hợp tác xã", NEW_SELLER),
                     ("Mã số hợp tác xã", "DEMO 6001 234 567"),
                     ("Địa chỉ trụ sở", "Thôn 7, xã Ea Kênh, huyện Krông Pắc, Đắk Lắk"),
                     ("Ngành nghề", "Trồng cây cà phê; sơ chế, bảo quản\ncà phê nhân"),
                     ("Vốn điều lệ", "2.500.000.000 đồng"),
                     ("Người đại diện", "Ông H'Mư Êban – Giám đốc"),
                     ("Đăng ký lần đầu", "15/03/2019"),
                 ])
id_card("1-dang-ky-tai-khoan/seller-moi/cccd-giam-doc", (
    "H'Mư Êban", "DEMO-066 078 001 234", "12/05/1978", "Nam", "Krông Pắc, Đắk Lắk",
    "Xã Ea Kênh, Krông Pắc, Đắk Lắk", "20/09/2021", "12/05/2038"))
id_card("1-dang-ky-tai-khoan/seller-moi/cccd-nguoi-duoc-uy-quyen", (
    "Lê Thị Mai", "DEMO-066 190 004 567", "03/11/1990", "Nữ", "Krông Pắc, Đắk Lắk",
    "Xã Ea Kênh, Krông Pắc, Đắk Lắk", "14/06/2022", "03/11/2030"))
authorization("1-dang-ky-tai-khoan/seller-moi/giay-uy-quyen.pdf", "DEMO-UQ-2026/015", NEW_SELLER,
              ("Ông H'Mư Êban", "Giám đốc", "DEMO-066 078 001 234"),
              ("Bà Lê Thị Mai", "Kế toán trưởng", "DEMO-066 190 004 567"),
              "Đăng ký tài khoản, đăng lô đất, niêm yết cà phê,\nđàm phán và ký hợp đồng mua bán trên AgriContract",
              "31/12/2027")

NEW_BUYER = "Công ty CP Thương mại Cà phê Sài Gòn Xanh"
business_license("1-dang-ky-tai-khoan/buyer-moi/giay-chung-nhan-dang-ky-doanh-nghiep.pdf",
                 "SỞ TÀI CHÍNH TP. HỒ CHÍ MINH", "GIẤY CHỨNG NHẬN ĐĂNG KÝ DOANH NGHIỆP", "DEMO-DN-0318-765-432", [
                     ("Tên doanh nghiệp", NEW_BUYER),
                     ("Mã số doanh nghiệp", "DEMO 0318 765 432"),
                     ("Địa chỉ trụ sở", "120 Hoàng Văn Thụ, P. 9, Q. Phú Nhuận,\nTP. Hồ Chí Minh"),
                     ("Ngành nghề", "Bán buôn cà phê; xuất khẩu nông sản"),
                     ("Vốn điều lệ", "15.000.000.000 đồng"),
                     ("Người đại diện", "Bà Trương Ngọc Diệp – Tổng giám đốc"),
                     ("Đăng ký lần đầu", "08/08/2016"),
                 ])
id_card("1-dang-ky-tai-khoan/buyer-moi/cccd-tong-giam-doc", (
    "Trương Ngọc Diệp", "DEMO-079 182 009 876", "21/02/1982", "Nữ", "Quận 3, TP. Hồ Chí Minh",
    "Phường 9, Phú Nhuận, TP. Hồ Chí Minh", "02/03/2022", "21/02/2042"))
id_card("1-dang-ky-tai-khoan/buyer-moi/cccd-truong-phong-thu-mua", (
    "Đỗ Quốc Bảo", "DEMO-079 088 006 543", "17/07/1988", "Nam", "Thủ Đức, TP. Hồ Chí Minh",
    "Phường 9, Phú Nhuận, TP. Hồ Chí Minh", "11/01/2022", "17/07/2028"))
authorization("1-dang-ky-tai-khoan/buyer-moi/giay-uy-quyen.pdf", "DEMO-UQ-2026/082", NEW_BUYER,
              ("Bà Trương Ngọc Diệp", "Tổng giám đốc", "DEMO-079 182 009 876"),
              ("Ông Đỗ Quốc Bảo", "Trưởng phòng Thu mua", "DEMO-079 088 006 543"),
              "Đăng ký tài khoản, gửi đề nghị mua, đàm phán, ký và\nthực hiện hợp đồng mua cà phê trên AgriContract",
              "30/06/2027")

# Same paperwork for the seeded actors, so a reviewer opening their KYC sees matching documents.
for folder, kind, issuer, ref, org, code, address, rep, rep_id in [
    ("seller1-htx-ea-tu", "GIẤY CHỨNG NHẬN ĐĂNG KÝ HỢP TÁC XÃ", "SỞ TÀI CHÍNH TỈNH ĐẮK LẮK", "DEMO-HTX-40-07-000045",
     "HTX Nông nghiệp Dịch vụ Cà phê Ea Tu", "DEMO 6001 112 233", "Thôn 4, xã Ea Tu, TP. Buôn Ma Thuột, Đắk Lắk",
     "Ông Y Bhin Niê – Giám đốc", ("Y Bhin Niê", "DEMO-066 075 002 468", "09/09/1975", "Nam", "Buôn Ma Thuột, Đắk Lắk",
                                   "Xã Ea Tu, Buôn Ma Thuột, Đắk Lắk", "05/04/2021", "09/09/2035")),
    ("seller2-ho-kd-cu-mgar", "GIẤY CHỨNG NHẬN ĐĂNG KÝ HỘ KINH DOANH", "UBND HUYỆN CƯ M'GAR", "DEMO-HKD-40-F-008812",
     "Hộ kinh doanh Cà phê Cư M'gar", "DEMO 40F8 008 812", "Buôn Ea Mdroh, xã Quảng Hiệp, huyện Cư M'gar, Đắk Lắk",
     "Ông Nguyễn Văn Thành – Chủ hộ", ("Nguyễn Văn Thành", "DEMO-066 081 003 579", "25/12/1981", "Nam",
                                      "Cư M'gar, Đắk Lắk", "Xã Quảng Hiệp, Cư M'gar, Đắk Lắk", "18/08/2021", "25/12/2041")),
    ("buyer1-xuat-khau-tay-nguyen", "GIẤY CHỨNG NHẬN ĐĂNG KÝ DOANH NGHIỆP", "SỞ TÀI CHÍNH TP. HỒ CHÍ MINH",
     "DEMO-DN-0312-468-135", "Công ty TNHH Xuất khẩu Cà phê Tây Nguyên", "DEMO 0312 468 135",
     "58 Nguyễn Thị Thập, P. Tân Phú, Quận 7, TP. Hồ Chí Minh", "Ông Trần Minh Khoa – Giám đốc",
     ("Trần Minh Khoa", "DEMO-079 084 007 531", "30/04/1984", "Nam", "Quận 7, TP. Hồ Chí Minh",
      "Phường Tân Phú, Quận 7, TP. Hồ Chí Minh", "22/02/2022", "30/04/2044")),
]:
    base = f"1-dang-ky-tai-khoan/tai-khoan-co-san/{folder}"
    business_license(f"{base}/giay-chung-nhan-dang-ky.pdf", issuer, kind, ref, [
        ("Tên", org), ("Mã số", code), ("Địa chỉ", address),
        ("Ngành nghề", "Cà phê nhân (trồng, sơ chế, mua bán)"), ("Người đại diện", rep)])
    id_card(f"{base}/cccd-nguoi-dai-dien", rep_id)

# Rejected on purpose: a blurred, unreadable licence for the "từ chối hồ sơ" branch.
im = Image.new("RGBA", (1240, 1754), (215, 215, 210))
d = ImageDraw.Draw(im)
for y in range(200, 1500, 60):
    d.rectangle((120, y, 1120, y + 18), fill=(185, 185, 180))
d.text((120, 100), "Ảnh chụp mờ, không đọc được số đăng ký", font=font(36, True), fill="#555")
watermark(im)
save(im, "1-dang-ky-tai-khoan/bi-tu-choi/giay-phep-chup-mo.jpg")

# ================================================================ 2. Plots (BF-02)

kml("2-lo-dat/lo-LOW_RISK.kml", [("Hộ Nguyễn Thị Lan", 0.43, square(108.0600, 12.6800))])
kml("2-lo-dat/lo-HIGH_RISK.kml", [("Hộ Y Thắng Mlô", 0.43, square(108.1300, 12.7300))])
kml("2-lo-dat/lo-INCONCLUSIVE.kml", [("Hộ Lê Văn Bình", 0.43, square(108.1600, 12.6400))])
kml("2-lo-dat/nhieu-lo-1-loi.kml", [
    ("Hộ Phạm Văn Hùng", 1.2, point(108.07, 12.69)),
    ("Hộ lỗi (đường thẳng, không phải vùng)", 1.0,
     "<LineString><coordinates>108.07,12.69 108.08,12.70</coordinates></LineString>")])
photo("2-lo-dat/anh-thuc-dia-vuon-ca-phe.jpg", "Ảnh thực địa – vườn cà phê Robusta",
      ["Hộ Y Thắng Mlô, xã Ea Tu, Đắk Lắk – cây 8 năm tuổi", "Vị trí và giờ chụp: xem EXIF của ảnh"])
photo("2-lo-dat/anh-thuc-dia-ranh-gioi.jpg", "Ảnh thực địa – ranh giới lô với rừng",
      ["Cột mốc ranh giới phía bắc lô, cách bìa rừng ~300 m", "Vị trí và giờ chụp: xem EXIF của ảnh"], scene="border")
photo("2-lo-dat/anh-san-pham-ca-phe-nhan.jpg", "Cà phê nhân Robusta sàng 16",
      ["Vụ 2026/27, độ ẩm 12,5 %, tạp chất 0,5 %"], scene="beans")

# Field photos for a live UC11 upload on the plot of lo-HIGH_RISK.kml: GPS at its centre, taken "now".
# The API refuses photos older than 7 days, so run this script again before a demo that is more than 7 days away.
for name in ("anh-thuc-dia-vuon-ca-phe", "anh-thuc-dia-ranh-gioi"):
    path = OUT / f"2-lo-dat/{name}.jpg"
    subprocess.run(["python3", str(OUT.parent / "seed" / "stamp-exif.py"), str(path), str(path), "12.7303", "108.1303"],
                   check=True)

# Product pictures (0-anh-san-pham) are real photos from Wikimedia Commons, kept as files: see their CREDITS.md.
a4("2-lo-dat/trich-luc-ban-do-dia-chinh.pdf", ["VĂN PHÒNG ĐĂNG KÝ ĐẤT ĐAI ĐẮK LẮK (MẪU DEMO)"] + NATION,
   "TRÍCH LỤC BẢN ĐỒ ĐỊA CHÍNH", "DEMO-TL-2026-1188", [
       ("Thửa đất số", "112, tờ bản đồ số 27"), ("Địa chỉ", "Xã Ea Tu, TP. Buôn Ma Thuột, Đắk Lắk"),
       ("Diện tích", "4.300 m²"), ("Mục đích sử dụng", "Đất trồng cây lâu năm (cà phê)"),
       ("Người sử dụng", "Hộ ông Y Thắng Mlô")],
   stamp=["MẪU DEMO", "VP ĐĂNG KÝ", "ĐẤT ĐAI"])

# ================================================================ 3. Clean delivery (BF-04)

weigh_slip("3-giao-hang-sach/seller-phieu-can-1000kg.jpg", "BÊN BÁN", "DEMO-PC-2026-1201", 1000, 17, "47C-123.45")
weigh_slip("3-giao-hang-sach/buyer-phieu-can-1000kg.jpg", "BÊN MUA (KHO NHẬN)", "DEMO-PC-KHO-0981", 1000, 17,
           "47C-123.45", extra=[("Kho nhận", "Kho Tân Phú, Quận 7, TP.HCM")])
a4("3-giao-hang-sach/seller-phieu-giao-hang.pdf", ["HTX NÔNG NGHIỆP DỊCH VỤ CÀ PHÊ EA TU (MẪU DEMO)"],
   "PHIẾU GIAO HÀNG", "DEMO-PGH-2026-0451", [
       ("Bên giao", "HTX Nông nghiệp Dịch vụ Cà phê Ea Tu"), ("Bên nhận", "Công ty TNHH Xuất khẩu Cà phê Tây Nguyên"),
       ("Hàng hoá", "Cà phê nhân Robusta sàng 16"), ("Khối lượng", "1.000 kg (17 bao)"),
       ("Phương tiện", "Xe tải 47C-123.45")])

# ================================================================ 4. Dispute → inspection → ruling (BF-04)

weigh_slip("4-tranh-chap/seller-phieu-can-1000kg.jpg", "BÊN BÁN", "DEMO-PC-2026-1215", 1000, 17, "47C-678.90")
weigh_slip("4-tranh-chap/buyer-phieu-can-920kg.jpg", "BÊN MUA (KHO NHẬN)", "DEMO-PC-KHO-1033", 920, 16,
           "47C-678.90", extra=[("Ghi chú", "Thiếu 1 bao, 1 bao rách")])
photo("4-tranh-chap/buyer-anh-bao-rach.jpg", "Bao hàng rách khi dỡ tại kho",
      ["Kho Tân Phú, 15/12/2026 – lô 47C-678.90"], scene="sacks")
a4("4-tranh-chap/inspector-bien-ban-giam-dinh.pdf",
   ["CÔNG TY CP GIÁM ĐỊNH CÀ PHÊ VÀ HÀNG HOÁ ĐẮK LẮK (MẪU DEMO)"], "BIÊN BẢN GIÁM ĐỊNH CẤP 1.5",
   "DEMO-GD-2026-0077", [
       ("Hàng hoá", "Cà phê nhân Robusta sàng 16"), ("Khối lượng đo", "920 kg"),
       ("Khối lượng chấp nhận", "920 kg"), ("Độ ẩm", "12,5 %"), ("Tạp chất", "0,5 %"), ("Hạt đen vỡ", "3,0 %"),
       ("Kết luận", "Chất lượng đạt hợp đồng; thiếu 80 kg so với\nphiếu cân bên bán")],
   stamp=["MẪU DEMO", "GIÁM ĐỊNH", "ĐẮK LẮK"])
a4("4-tranh-chap/seller-bang-chung-bo-sung.pdf", ["HTX NÔNG NGHIỆP DỊCH VỤ CÀ PHÊ EA TU (MẪU DEMO)"],
   "BẰNG CHỨNG BỔ SUNG", "DEMO-BC-2026-0012", [
       ("Nội dung", "Bản sao sổ cân của kho HTX ngày xuất hàng"), ("Khối lượng xuất kho", "1.000 kg (17 bao)")])

# ================================================================ 5. BF-05

a4("5-vi-pham-bat-kha-khang/bat-kha-khang-xac-nhan-ubnd.pdf", ["UBND XÃ EA TU (MẪU DEMO)"] + NATION,
   "XÁC NHẬN THIỆT HẠI DO THIÊN TAI", "DEMO-XN-2026-031", [
       ("Sự kiện", "Mưa lũ ngày 10–12/12/2026, ngập kho thôn 4"),
       ("Đơn vị bị ảnh hưởng", "HTX Nông nghiệp Dịch vụ Cà phê Ea Tu"),
       ("Thiệt hại", "Khoảng 6 tấn cà phê nhân trong kho bị ngập")],
   stamp=["MẪU DEMO", "UBND", "XÃ EA TU"])
photo("5-vi-pham-bat-kha-khang/bat-kha-khang-anh-ngap-kho.jpg", "Kho cà phê bị ngập",
      ["Thôn 4, xã Ea Tu – 11/12/2026"], scene="flood")
a4("5-vi-pham-bat-kha-khang/vi-pham-khong-giao-hang.pdf", ["CÔNG TY TNHH XUẤT KHẨU CÀ PHÊ TÂY NGUYÊN (MẪU DEMO)"],
   "BIÊN BẢN GHI NHẬN KHÔNG GIAO HÀNG", "DEMO-VP-2026-004", [
       ("Hạn giao", "Theo đợt giao trong hợp đồng"), ("Thực tế", "Quá hạn giao + ân hạn, chưa nhận được hàng"),
       ("Liên hệ bên bán", "Đã gọi 3 lần, không phản hồi")])

# ================================================================ 6. Files the system must reject

im = Image.new("RGB", (400, 300), (230, 230, 230))
ImageDraw.Draw(im).text((20, 130), "Tệp GIF – sai định dạng", font=font(28), fill="black")
p = OUT / "6-tep-bi-tu-choi/sai-dinh-dang.gif"
p.parent.mkdir(parents=True, exist_ok=True)
im.save(p)
(OUT / "6-tep-bi-tu-choi/gia-anh.jpg").write_text("Đây là tệp văn bản đổi đuôi thành .jpg\n", encoding="utf-8")

for f in sorted(OUT.rglob("*.*")):
    if f.name != pathlib.Path(__file__).name:
        print(f.relative_to(OUT), f.stat().st_size)

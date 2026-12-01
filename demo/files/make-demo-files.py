#!/usr/bin/env python3
"""Writes every file a presenter uploads during the demo, into the folder of this script (AgriContract/demo/files).
   python3 demo/files/make-demo-files.py

All people, companies and document numbers are invented. Every page and card carries a "DỮ LIỆU DEMO" watermark
and the ID cards use a plain made-up layout (no national emblem, no real card design): they only stand in for
the scans a real user would upload, they are not usable as documents."""
from email.message import EmailMessage
from email.policy import SMTP
import pathlib
import subprocess
from PIL import Image, ImageDraw, ImageFilter, ImageFont, ImageOps

OUT = pathlib.Path(__file__).resolve().parent
MARK = "DỮ LIỆU DEMO – KHÔNG CÓ GIÁ TRỊ"
_FONT = subprocess.run(["fc-match", "-f", "%{file}", "sans:lang=vi"], capture_output=True, text=True).stdout
_BOLD = subprocess.run(["fc-match", "-f", "%{file}", "sans:bold:lang=vi"], capture_output=True, text=True).stdout


SERIF = subprocess.check_output(["fc-match", "-f", "%{file}", "serif:lang=vi"], text=True)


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

def wrapped(draw, value, face, width):
    lines = []
    for paragraph in value.split("\n"):
        line = ""
        for word in paragraph.split():
            candidate = (line + " " + word).strip()
            if line and draw.textlength(candidate, font=face) > width:
                lines.append(line)
                line = word
            else:
                line = candidate
        lines.append(line)
    return lines


def a4(rel, header, title, ref, rows, footer=None, stamp=None):
    im = Image.new("RGB", (1240, 1754), "#fffefb")
    d = ImageDraw.Draw(im)
    ink, accent = "#222c29", "#28594f"
    left, right = 100, 1140
    d.rectangle((left, 90, left + 16, 163), fill=accent)
    y = 89
    for label in header:
        for line in wrapped(d, label, font(22, True), 995):
            d.text((140, y), line, font=font(22, True), fill=ink)
            y += 34
    y += 25
    d.line((left, y, right, y), fill=accent, width=3)
    d.text((left, y + 22), ref, font=font(21), fill=accent)
    y += 92
    title_font = ImageFont.truetype(SERIF, 51)
    for line in wrapped(d, title, title_font, right - left):
        d.text((left, y), line, font=title_font, fill=ink)
        y += 76
    y += 34
    for label, value in rows:
        keys = wrapped(d, label, font(25), 295)
        values = wrapped(d, value, font(29), 676)
        for x, lines, face, color in [(left, keys, font(25), accent), (440, values, font(29), ink)]:
            for i, line in enumerate(lines):
                d.text((x, y + 42*i), line, font=face, fill=color)
        y += 42 * max(len(keys), len(values)) + 34
        d.line((left, y - 15, right, y - 15), fill="#cdd3ce")
    for paragraph in footer or []:
        for line in wrapped(d, paragraph, font(23), 1040):
            d.text((left, y + 12), line, font=font(23), fill=ink)
            y += 38
    if y > 1420:
        raise ValueError(f"Content overflows {rel}: {y}")
    if rel.endswith("trich-luc-ban-do-dia-chinh.pdf"):
        d.rectangle((100, 976, 1140, 1398), fill="#edf1e8")
        d.polygon([(405, 1018), (694, 1018), (694, 1307), (405, 1307)], fill="#d6e5ce", outline=accent, width=4)
        d.text((550, 1140), "Thửa 112", anchor="mt", font=font(28, True), fill=ink)
        d.text((550, 1194), "4.300 m²", anchor="mt", font=font(23), fill=ink)
        d.polygon([(963, 1029), (955, 1051), (971, 1051)], fill=accent)
        d.text((981, 1026), "Bắc", font=font(23), fill=ink)
        d.text((128, 1345), "Sơ đồ vị trí thửa đất • minh hoạ, không theo tỷ lệ", font=font(21), fill=accent)
    if stamp:
        d.rectangle((797, 1450, right, 1550), outline=accent, width=2)
        for i, line in enumerate(stamp):
            d.text((968, 1454 + i*30), line, anchor="mt", font=font(19, True), fill=accent)
    d.line((left, 1628, right, 1628), fill=accent, width=2)
    d.text((left, 1650), MARK, font=font(20, True), fill=accent)
    d.text((right, 1650), "01 / 01", font=font(20), anchor="rt", fill=ink)
    save(im, rel)
    if rel.endswith("seller-moi/giay-chung-nhan-dang-ky-htx.pdf"):
        blurred = im.resize((900, 1273)).filter(ImageFilter.GaussianBlur(7))
        watermark(blurred)
        save(blurred, "1-dang-ky-tai-khoan/bi-tu-choi/giay-phep-chup-mo.jpg")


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
        im = Image.new("RGB", (1160, 740), "#e2e0da")
        d = ImageDraw.Draw(im)
        d.rounded_rectangle((50, 44, 1110, 696), 34, fill="#f9f8f2", outline="#bbc9bc", width=2)
        d.text((99, 82), "HỒ SƠ ĐỊNH DANH", font=font(25, True), fill="#35574b")
        d.text((1056, 83), "MẶT TRƯỚC" if side == "mat-truoc" else "MẶT SAU",
               anchor="rt", font=font(22), fill="#35574b")
        d.line((100, 146, 1060, 146), width=2, fill="#92a59a")
        d.text((98, 174), name, font=ImageFont.truetype(SERIF, 61), fill="#1d392f")
        d.text((102, 265), number, font=font(29), fill="#35574b")
        if side == "mat-truoc":
            fields = [("Ngày sinh", dob), ("Giới tính", sex), ("Quê quán", hometown)]
        else:
            fields = [("Ngày cấp", issued), ("Có giá trị đến", expires), ("Nơi thường trú", residence)]
        for i, (label, value) in enumerate(fields):
            y = 352 + 73*i
            d.text((102, y), label, font=font(25), fill="#577168")
            d.text((371, y), value, font=font(28, True), fill="#202c27")
        d.rectangle((51, 602, 1109, 652), fill="#dbe6dc")
        d.text((101, 611), MARK, font=font(23, True), fill="#35574b")
        save(im, f"{prefix}-{side}.jpg")


# ---------------------------------------------------------------- photos and slips

def photo(rel, title, source, caption):
    with Image.open(source) as original:
        im = ImageOps.fit(original.convert("RGB"), (1400, 980))
    d = ImageDraw.Draw(im)
    d.rectangle((0, 824, 1400, 980), fill="#22392f")
    d.text((48, 840), title, font=font(38, True), fill="white")
    d.text((48, 909), caption + "   •   Ảnh minh hoạ demo", font=font(25), fill="white")
    save(im, rel)


def weigh_slip(rel, side, ref, weight, bags, plate, extra=()):
    received = "MUA" in side
    disputed = "4-tranh-chap/" in rel and "/ea-tu/" not in rel
    station = "Kho nhận Tây Nguyên" if received else ("Kho Cư M’gar" if disputed else "Kho HTX Ea Tu")
    im = Image.new("RGB", (1280, 990), "#faf8f1")
    d = ImageDraw.Draw(im)
    ink = "#222824"
    def line(y, label, value):
        d.text((86, y), label, font=font(27), fill=ink)
        d.text((1190, y), value, font=font(29, True), anchor="rt", fill=ink)
    d.text((86, 57), station.upper(), font=font(32, True), fill=ink)
    d.text((1190, 60), ref, font=font(22), anchor="rt", fill=ink)
    d.line((86, 129, 1190, 129), fill=ink, width=4)
    d.text((86, 152), "Phiếu cân nhập kho" if received else "Phiếu cân xuất kho",
           font=ImageFont.truetype(SERIF, 64), fill=ink)
    line(284, "Phương tiện", plate)
    line(351, "Hàng hoá", f"Cà phê Robusta sàng {18 if disputed else 16}   /   {bags} bao")
    line(418, "Cân toàn bộ", f"{weight + 9450:,} kg".replace(",", "."))
    line(485, "Tự trọng xe", "9.450 kg")
    d.rectangle((86, 572, 1190, 704), fill=ink)
    d.text((118, 620), "KHỐI LƯỢNG TỊNH", font=font(27, True), fill="white")
    d.text((1158, 590), f"{weight:,} kg".replace(",", "."), font=font(65, True), anchor="rt", fill="white")
    for i, (label, value) in enumerate(extra):
        line(758 + i*52, label, value)
    d.line((86, 876, 1190, 876), fill=ink)
    d.text((86, 905), MARK, font=font(20), fill=ink)
    save(im, rel)
    register = rel.replace("-phieu-can-", "-so-can-")
    weigh_register(register, station, ref, weight, bags, plate, received)


def weigh_register(rel, station, ref, weight, bags, plate, received):
    page = Image.new("RGB", (1440, 980), "#f5efdc")
    draw = ImageDraw.Draw(page)
    blue, rule = "#243d74", "#9ea99c"
    for y in range(80, 940, 48):
        draw.line((62, y, 1378, y), fill="#dddfcf")
    draw.line((110, 40, 110, 922), fill="#c99188", width=2)
    draw.text((148, 91), station.upper(), font=font(25, True), fill=blue)
    draw.text((145, 155), "Sổ theo dõi cân xe", font=ImageFont.truetype(SERIF, 61), fill=blue)
    draw.text((148, 282), f"Phiếu {ref}     •     Xe {plate}     •     {bags} bao cà phê", font=font(30), fill=blue)
    columns = [145, 328, 710, 982, 1325]
    rows = [("Lượt", "Trạng thái xe", "Khối lượng", "Diễn giải")]
    empty = ("Xe rỗng", "9.450 kg", "Tự trọng")
    loaded = ("Xe có hàng", f"{weight + 9450:,} kg".replace(",", "."), "Cả xe và hàng")
    first, second = (loaded, empty) if received else (empty, loaded)
    rows.extend([("01", *first), ("02", *second)])
    for index, cells in enumerate(rows):
        y = 388 + index * 85
        draw.line((columns[0], y, columns[-1], y), fill=rule, width=2)
        for x, cell in zip(columns, cells):
            draw.text((x + 16, y + 19), cell, font=font(29, index == 0), fill=blue)
    bottom = 388 + len(rows) * 85
    draw.line((columns[0], bottom, columns[-1], bottom), fill=rule, width=2)
    for x in columns:
        draw.line((x, 388, x, bottom), fill=rule, width=2)
    net = f"{weight:,}".replace(",", ".")
    draw.text((158, 702), f"Khối lượng hàng thực cân     {net} kg", font=font(40, True), fill=blue)
    draw.text((158, 860), MARK, font=font(21), fill="#60675d")
    save(page, rel)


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

# ================================================================ 2. Plots (BF-02)

kml("2-lo-dat/lo-LOW_RISK.kml", [("Hộ Nguyễn Thị Lan", 0.43, square(108.0600, 12.6800))])
kml("2-lo-dat/lo-HIGH_RISK.kml", [("Hộ Y Thắng Mlô", 0.43, square(108.1300, 12.7300))])
kml("2-lo-dat/lo-INCONCLUSIVE.kml", [("Hộ Lê Văn Bình", 0.43, square(108.1600, 12.6400))])
kml("2-lo-dat/nhieu-lo-1-loi.kml", [
    ("Hộ Phạm Văn Hùng", 1.2, point(108.07, 12.69)),
    ("Hộ lỗi (đường thẳng, không phải vùng)", 1.0,
     "<LineString><coordinates>108.07,12.69 108.08,12.70</coordinates></LineString>")])
assets = OUT.parent / "assets"
products = OUT / "0-anh-san-pham"
photo("2-lo-dat/anh-thuc-dia-vuon-ca-phe.jpg", "Khảo sát cây trồng", products / "ca-phe-robusta-tren-cay.jpg",
      "Chi tiết cành mang quả")
photo("2-lo-dat/anh-thuc-dia-ranh-gioi.jpg", "Khảo sát ranh giới lô", assets / "vuon.jpg",
      "Toàn cảnh khu canh tác")
photo("2-lo-dat/anh-san-pham-ca-phe-nhan.jpg", "Mẫu cà phê nhân Robusta", products / "robusta-sang-16.jpg",
      "Mẫu đối chiếu ngoại quan")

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
photo("4-tranh-chap/buyer-anh-bao-rach.jpg", "Kiểm tra bao khi dỡ hàng", assets / "bao.jpg",
      "Hồ sơ kiểm đếm KD-1033")
for base, grade in [("4-tranh-chap", 18), ("4-tranh-chap/ea-tu", 16)]:
    a4(f"{base}/inspector-bien-ban-giam-dinh.pdf",
       ["CÔNG TY CP GIÁM ĐỊNH CÀ PHÊ VÀ HÀNG HOÁ ĐẮK LẮK (MẪU DEMO)"], "BIÊN BẢN GIÁM ĐỊNH CẤP 1.5",
       "DEMO-GD-2026-0077", [
           ("Hàng hoá", f"Cà phê nhân Robusta sàng {grade}"), ("Khối lượng đo", "920 kg"),
           ("Khối lượng chấp nhận", "920 kg"), ("Độ ẩm", "12,5 %"), ("Tạp chất", "0,5 %"), ("Hạt đen vỡ", "3,0 %"),
           ("Kết luận", "Chất lượng đạt hợp đồng; thiếu 80 kg so với\nphiếu cân bên bán")],
       stamp=["MẪU DEMO", "GIÁM ĐỊNH", "ĐẮK LẮK"])
a4("4-tranh-chap/seller-bang-chung-bo-sung.pdf", ["HỘ KINH DOANH CÀ PHÊ CƯ M’GAR"],
   "BẰNG CHỨNG BỔ SUNG", "DEMO-BC-2026-0012", [
       ("Nội dung", "Bản sao sổ cân của hộ kinh doanh ngày xuất hàng"), ("Khối lượng xuất kho", "1.000 kg (17 bao)")])

# ================================================================ 5. BF-05

a4("5-vi-pham-bat-kha-khang/bat-kha-khang-xac-nhan-ubnd.pdf", ["UBND XÃ EA TU (MẪU DEMO)"] + NATION,
   "XÁC NHẬN THIỆT HẠI DO THIÊN TAI", "DEMO-XN-2026-031", [
       ("Sự kiện", "Mưa lũ ngày 10–12/12/2026, ngập kho thôn 4"),
       ("Đơn vị bị ảnh hưởng", "HTX Nông nghiệp Dịch vụ Cà phê Ea Tu"),
       ("Thiệt hại", "Khoảng 6 tấn cà phê nhân trong kho bị ngập")],
   stamp=["MẪU DEMO", "UBND", "XÃ EA TU"])
photo("5-vi-pham-bat-kha-khang/bat-kha-khang-anh-ngap-kho.jpg", "Ngập khu vực kho hàng", assets / "ngap.jpg",
      "Phụ lục hồ sơ kiểm kê KK-031")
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

weigh_slip("4-tranh-chap/ea-tu/seller-phieu-can-1000kg.jpg", "BÊN BÁN", "DEMO-PC-ET-1215", 1000, 17, "47C-678.90")
weigh_slip("4-tranh-chap/ea-tu/buyer-phieu-can-920kg.jpg", "BÊN MUA", "DEMO-PC-KHO-1033", 920, 16,
           "47C-678.90", extra=[("Ghi chú", "Thiếu 1 bao, 1 bao rách")])

for side, label, ref in [("seller", "BÊN BÁN", "DEMO-PC-2026-1190"),
                         ("buyer", "BÊN MUA", "DEMO-PC-KHO-0967")]:
    weigh_slip(f"3-giao-hang-sach/{side}-phieu-can-2000kg.jpg", label, ref, 2000, 34, "47C-123.45")
for side, label, ref in [("seller", "BÊN BÁN", "DEMO-PC-2026-1220"),
                         ("buyer", "BÊN MUA", "DEMO-PC-KHO-1040")]:
    weigh_slip(f"3-giao-hang-sach/{side}-phieu-can-1500kg.jpg", label, ref, 1500, 25, "47C-123.45")

a4("3-giao-hang-sach/buyer-bien-ban-nhap-kho.pdf", ["KHO NHẬN • CÀ PHÊ TÂY NGUYÊN"],
   "Biên bản nhập kho", "DEMO-NK-0981", [
       ("Chứng từ đối chiếu", "Phiếu cân DEMO-PC-KHO-0981"),
       ("Bên giao", "HTX Nông nghiệp Dịch vụ Cà phê Ea Tu"),
       ("Số lượng thực nhận", "17 bao, khối lượng tịnh 1.000 kg"),
       ("Ngoại quan", "Đường chỉ miệng bao nguyên vẹn. Không ghi nhận bao ẩm hoặc rách."),
       ("Vị trí nhập", "Dãy B, ô B-04 • lô Robusta sàng 16")])

a4("4-tranh-chap/buyer-bien-ban-kiem-dem.pdf", ["KHO NHẬN • CÀ PHÊ TÂY NGUYÊN"],
   "Biên bản kiểm đếm khi dỡ hàng", "DEMO-KD-1033", [
       ("Phương tiện", "47C-678.90"), ("Theo phiếu xuất", "17 bao • 1.000 kg"),
       ("Kiểm đếm tại cửa kho", "16 bao, trong đó một bao rách đường may."),
       ("Phiếu cân nhập", "DEMO-PC-KHO-1033 • 920 kg tịnh"),
       ("Chênh lệch", "Thiếu 80 kg. Tách bao rách để hai bên cùng kiểm tra.")])

a4("4-tranh-chap/level-2-ket-qua-do-lai.pdf", ["PHÒNG THỬ NGHIỆM CÀ PHÊ • MẪU DEMO"],
   "Báo cáo giám định cấp 2", "DEMO-L2-0077", [
       ("Đối tượng", "Lô Robusta • phiếu kho DEMO-PC-KHO-1033"),
       ("Phương pháp", "Kiểm đếm bao, cân lại toàn lô và lấy mẫu gộp ở kho nhận."),
       ("Đo được / chấp nhận", "920 kg / 920 kg"), ("Độ ẩm", "12,5 %"),
       ("Tạp chất / hạt đen vỡ", "0,5 % / 3,0 %"), ("Kết quả", "Chênh lệch 80 kg so với phiếu xuất.")])

a4("5-vi-pham-bat-kha-khang/seller-bang-ke-ton-kho.pdf", ["HTX CÀ PHÊ EA TU • KHO THÔN 4"],
   "Bảng kê hàng sau ngập", "DEMO-KK-031", [
       ("Địa điểm kiểm kê", "Kho thôn 4, xã Ea Tu"), ("Khu vực bị ảnh hưởng", "Dãy sát cửa nhập hàng"),
       ("Hàng bị ngập toàn kho", "Ước tính 6.000 kg cà phê nhân."),
       ("Đợt giao liên quan", "Cam kết 3.000 kg, còn 1.000 kg có thể giao."),
       ("Biện pháp tại kho", "Chuyển bao khô lên kệ cao, đánh dấu và cách ly các bao bị ướt.")])

# Two distinct UC11 validation failures for the same high-risk plot.
source = OUT / "2-lo-dat/anh-thuc-dia-vuon-ca-phe.jpg"
save(Image.open(source).convert("RGB"), "6-tep-bi-tu-choi/anh-thuc-dia-thieu-gps.jpg")
subprocess.run(["python3", str(OUT.parent / "seed/stamp-exif.py"), str(source),
                str(OUT / "6-tep-bi-tu-choi/anh-thuc-dia-ngoai-lo.jpg"), "12.7403", "108.1303"], check=True)


a4("4-tranh-chap/ea-tu/inspector-giam-dinh-do-am.pdf",
   ["GIÁM ĐỊNH CÀ PHÊ • PHÒNG THỬ NGHIỆM"], "Biên bản giám định độ ẩm", "DEMO-GD-ET-0082", [
       ("Đối tượng", "Cà phê Robusta sàng 16 • đợt giao 1.000 kg của HTX Ea Tu"),
       ("Cân tại kho nhận", "1.000 kg tịnh • khối lượng chấp nhận 1.000 kg"),
       ("Lấy mẫu", "Lấy mẫu gộp từ ba vị trí trong lô, trộn đều trước khi đo."),
       ("Độ ẩm đo được", "13,7 % (mức cam kết 12,5 %)"),
       ("Tạp chất", "0,5 %"), ("Hạt đen vỡ", "3,0 %"),
       ("Nhận xét", "Khối lượng giao đủ. Độ ẩm mẫu vượt mức cam kết 1,2 điểm phần trăm.")])

# Supporting paperwork for the planned layer-3 and public representative workflows.
plot_folder = "2-lo-dat/ho-so-phap-ly"
a4(f"{plot_folder}/giay-chung-nhan-quyen-su-dung-dat.pdf", ["HỒ SƠ ĐỊA CHÍNH • XÃ EA TU"],
   "Giấy chứng nhận quyền sử dụng đất", "DEMO-QSD-112", [
       ("Người sử dụng đất", "Hộ ông Y Thắng Mlô"), ("Thửa đất", "Thửa 112, tờ bản đồ số 27"),
       ("Địa chỉ", "Xã Ea Tu, Đắk Lắk"), ("Diện tích", "4.300 m²"),
       ("Mục đích sử dụng", "Đất trồng cây lâu năm"), ("Hồ sơ đối chiếu", "Trích lục DEMO-TL-2026-1188")])
a4(f"{plot_folder}/cong-van-xac-nhan-hien-trang.pdf", ["UBND XÃ EA TU • BỘ PHẬN ĐỊA CHÍNH"],
   "Công văn xác nhận hiện trạng sử dụng đất", "DEMO-CV-112", [
       ("Kính gửi", "Hộ ông Y Thắng Mlô"), ("Địa điểm", "Thửa 112, tờ bản đồ số 27, xã Ea Tu"),
       ("Hiện trạng ghi nhận", "Cà phê trồng trên diện tích kê khai 4.300 m²."),
       ("Tài liệu đối chiếu", "Trích lục DEMO-TL-2026-1188 và hồ sơ địa chính của thửa đất."),
       ("Phạm vi xác nhận", "Hiện trạng sử dụng tại thời điểm khảo sát.")])
for filename, title, request in [
    ("thu-hoi-uy-quyen", "Đơn thu hồi ủy quyền", "Thu hồi quyền đại diện của bà Lê Thị Mai theo giấy DEMO-UQ-2026/015."),
    ("phu-nhan-uy-quyen", "Đơn phủ nhận việc ủy quyền", "Tôi không lập giấy ủy quyền mà hồ sơ của bà Lê Thị Mai viện dẫn. Đề nghị đối chiếu bản gốc."),
    ("tam-dinh-chi-thanh-vien", "Đơn đề nghị tạm đình chỉ thành viên", "Đề nghị tạm đình chỉ quyền của bà Lê Thị Mai trong thời gian xác minh phạm vi ủy quyền."),
]:
    a4(f"1-dang-ky-tai-khoan/seller-moi/{filename}.pdf", ["HTX NÔNG NGHIỆP CÀ PHÊ KRÔNG PẮC"],
       title, f"DEMO-UQ-015/{filename.upper()}", [
           ("Người đề nghị", "H'Mư Êban • Giám đốc"), ("Hồ sơ liên quan", "DEMO-HTX-40-07-000123"),
           ("Nội dung yêu cầu", request), ("Giấy tờ kèm theo", "Bản chụp giấy tờ định danh của giám đốc.")],
       footer=["Người đại diện ký tên (mô phỏng): H'Mư Êban"])

# Documents for alternate outcomes in the service designs.
business_license("1-dang-ky-tai-khoan/seller-moi/dang-ky-thay-doi-dai-dien.pdf",
                 "SỞ TÀI CHÍNH TỈNH ĐẮK LẮK", "Đăng ký thay đổi người đại diện",
                 "DEMO-HTX-40-07-000123/L2", [
                     ("Hợp tác xã", NEW_SELLER), ("Mã số", "DEMO 6001 234 567"),
                     ("Đại diện trước thay đổi", "Ông H'Mư Êban"),
                     ("Đại diện sau thay đổi", "Bà Lê Thị Mai • Giám đốc"),
                     ("Lần đăng ký", "Thay đổi lần 2 • hồ sơ giả lập độc lập với nhánh ủy quyền")])

for party, issuer, ref, moisture in [
    ("seller", "HTX EA TU • BỘ PHẬN KIỂM PHẨM", "DEMO-KP-XUAT-82", "12,5 %"),
    ("buyer", "KHO TÂY NGUYÊN • BỘ PHẬN KIỂM PHẨM", "DEMO-KP-NHAP-82", "13,7 %"),
]:
    a4(f"4-tranh-chap/ea-tu/{party}-phieu-kiem-chat-luong.pdf", [issuer], "Phiếu kiểm phẩm lô hàng", ref, [
        ("Lô đối chiếu", "1.000 kg Robusta sàng 16 • phương tiện 47C-123.45"),
        ("Độ ẩm tại thời điểm kiểm", moisture), ("Tạp chất / hạt đen vỡ", "0,5 % / 3,0 %"),
        ("Cách lấy mẫu", "Trộn mẫu lấy ở ba vị trí trong lô trước khi đo độ ẩm.")])

breach = "5-vi-pham-bat-kha-khang"
a4(f"{breach}/nha-xe-xac-nhan-toi-kho.pdf", ["TỔ VẬN TẢI EA TU"], "Biên nhận vận chuyển tới điểm giao",
   "DEMO-VT-0451", [("Lệnh giao", "PGH-2026-0451 • 17 bao Robusta, 1.000 kg"),
   ("Biển số", "47C-123.45"), ("Điểm đến", "Kho nhận Tân Phú"),
   ("Nhật trình", "09:05 xe đến cổng. 09:20 tài xế liên hệ kho. 10:00 chưa có người nhận."),
   ("Người lập", "Điều phối vận tải • ghi theo sổ hành trình")])
a4(f"{breach}/seller-so-thu-hoach.pdf", ["TỔ SẢN XUẤT • HTX EA TU"], "Đối chiếu sản lượng thu hoạch",
   "DEMO-SL-008", [("Diện tích theo dõi", "0,43 ha"), ("Dự kiến khi chào bán", "1.000 kg cà phê nhân"),
   ("Số liệu nhập kho", "Ba lần nhập 310 kg, 290 kg và 320 kg. Tổng 920 kg."),
   ("Chênh lệch", "80 kg so với kế hoạch. Hồ sơ ghi nhận sản lượng thực thu.")])
a4(f"{breach}/dai-ly-xac-nhan-mua-ngoai.pdf", ["ĐIỂM THU MUA • ĐẠI LÝ MẪU"], "Xác nhận mua hàng",
   "DEMO-DL-008", [("Người giao", "Hộ kinh doanh Cà phê Cư M’gar"), ("Hàng nhận", "80 kg Robusta sàng 18"),
   ("Truy xuất", "Bao ghi mã xuất DEMO-PC-2026-1215, nhận riêng trước chuyến giao kho Tây Nguyên."),
   ("Người xác nhận", "Thủ kho đại lý • theo sổ thu mua ca sáng")])
a4(f"{breach}/thoa-thuan-hoa-giai.pdf", ["BIÊN BẢN GIỮA HAI BÊN"], "Thoả thuận hoà giải",
   "DEMO-HG-1033", [("Bên bán", "Hộ kinh doanh Cà phê Cư M’gar"),
   ("Bên mua", "Công ty TNHH Xuất khẩu Cà phê Tây Nguyên"), ("Đối chiếu", "Phiếu kho DEMO-PC-KHO-1033"),
   ("Kết quả thoả thuận", "Hai bên thống nhất thực nhận 920 kg và khép lại tranh chấp thiếu 80 kg.")],
   footer=["Đại diện bên bán (ký mô phỏng): Nguyễn Văn Thành", "Đại diện bên mua (ký mô phỏng): Trần Minh Khoa"])

a4("4-tranh-chap/inspector-chua-du-co-so.pdf", ["TỔ GIÁM ĐỊNH • CA NHẬP KHO"],
   "Biên bản giám định chưa đủ cơ sở", "DEMO-GD-0077-A", [
       ("Mã phiếu nhập", "DEMO-PC-KHO-1033"), ("Số cân ghi nhận", "920 kg"),
       ("Trở ngại", "Tem niêm phong của bao mẫu bị bong. Chưa xác định mẫu đại diện cho toàn lô."),
       ("Đề nghị", "Niêm phong mẫu mới với đại diện hai bên và giám định lại.")])

# Originals for the IMAP intake flow; preserve the PDF bytes from the manual path.
report_path = OUT / "4-tranh-chap/level-2-ket-qua-do-lai.pdf"
for has_report, filename in [(False, "xac-nhan-tiep-nhan"), (True, "gui-ket-qua")]:
    mail = EmailMessage(policy=SMTP)
    mail["From"] = "lab@giamdinh.example"
    mail["To"] = "intake@agricontract.local"
    mail["Cc"] = "buyer1@test.com, seller2@test.com"
    mail["Message-ID"] = f"<{filename}.demo-l2-0077@giamdinh.example>"
    mail["Subject"] = ("Kết quả giám định" if has_report else "Đã tiếp nhận") + " / Case: DEMO-L2-0077"
    mail.set_content("Kính gửi các bên,\n\n" + ("Xin gửi báo cáo giám định trong tệp đính kèm."
                     if has_report else "Phòng giám định xác nhận đã tiếp nhận yêu cầu."))
    if has_report:
        mail.add_attachment(report_path.read_bytes(), maintype="application", subtype="pdf", filename=report_path.name)
    (report_path.parent / f"level-2-{filename}.eml").write_bytes(mail.as_bytes())

subprocess.run(["python3", str(OUT.parent / "seed/stamp-exif.py"), str(source),
                str(OUT / "6-tep-bi-tu-choi/anh-thuc-dia-qua-han.jpg"), "12.7303", "108.1303",
                "2020:01:01 08:00:00"], check=True)


for f in sorted(OUT.rglob("*.*")):
    if f.name != pathlib.Path(__file__).name:
        print(f.relative_to(OUT), f.stat().st_size)

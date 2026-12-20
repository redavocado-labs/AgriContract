package com.agricontract.product.domain.model.vo;

// The 34 provincial units after Resolution 202/2025/QH15 (design §2.2.3). Seller-declared, independent of the
// coordinates, so it can later be cross-checked against them (#141). The display name is what listProvinces serves
// (#901), so every form and filter reads one list.
public enum Province {
    HA_NOI("Hà Nội"),
    HUE("Huế"),
    HAI_PHONG("Hải Phòng"),
    DA_NANG("Đà Nẵng"),
    HO_CHI_MINH("TP. Hồ Chí Minh"),
    CAN_THO("Cần Thơ"),
    LAI_CHAU("Lai Châu"),
    DIEN_BIEN("Điện Biên"),
    SON_LA("Sơn La"),
    LANG_SON("Lạng Sơn"),
    CAO_BANG("Cao Bằng"),
    TUYEN_QUANG("Tuyên Quang"),
    LAO_CAI("Lào Cai"),
    THAI_NGUYEN("Thái Nguyên"),
    PHU_THO("Phú Thọ"),
    BAC_NINH("Bắc Ninh"),
    HUNG_YEN("Hưng Yên"),
    NINH_BINH("Ninh Bình"),
    QUANG_NINH("Quảng Ninh"),
    THANH_HOA("Thanh Hóa"),
    NGHE_AN("Nghệ An"),
    HA_TINH("Hà Tĩnh"),
    QUANG_TRI("Quảng Trị"),
    QUANG_NGAI("Quảng Ngãi"),
    GIA_LAI("Gia Lai"),
    KHANH_HOA("Khánh Hòa"),
    LAM_DONG("Lâm Đồng"),
    DAK_LAK("Đắk Lắk"),
    DONG_NAI("Đồng Nai"),
    TAY_NINH("Tây Ninh"),
    VINH_LONG("Vĩnh Long"),
    DONG_THAP("Đồng Tháp"),
    CA_MAU("Cà Mau"),
    AN_GIANG("An Giang");

    private final String displayName;

    Province(String displayName) {
        this.displayName = displayName;
    }

    public String displayName() {
        return displayName;
    }
}

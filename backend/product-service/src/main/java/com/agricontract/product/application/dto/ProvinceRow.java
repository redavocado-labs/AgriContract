package com.agricontract.product.application.dto;

import com.agricontract.product.domain.model.vo.Province;

/** listProvinces row (#901): the code every API takes and the Vietnamese name to show. */
public record ProvinceRow(String code, String name) {

    public static ProvinceRow of(Province province) {
        return new ProvinceRow(province.name(), province.displayName());
    }
}

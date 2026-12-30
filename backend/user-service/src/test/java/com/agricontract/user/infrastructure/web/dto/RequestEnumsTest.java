package com.agricontract.user.infrastructure.web.dto;

import com.agricontract.user.domain.model.vo.BusinessType;
import com.agricontract.user.domain.model.vo.ConsentCode;
import com.agricontract.user.domain.model.vo.ConsentScopeType;
import com.agricontract.user.domain.model.vo.Role;
import com.agricontract.user.domain.model.vo.VerificationStatus;
import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;

/** The web enums must keep the same values as the domain ones, or a value would be refused or fail to map. */
class RequestEnumsTest {

    @Test
    void roleParam_coversEveryRole() {
        assertThat(Arrays.stream(RoleParam.values()).map(RoleParam::toDomain)).containsExactly(Role.values());
        assertThat(RoleParam.toDomain(null)).isNull();
    }

    @Test
    void verificationStatusParam_coversEveryStatus() {
        assertThat(Arrays.stream(VerificationStatusParam.values()).map(VerificationStatusParam::toDomain))
                .containsExactly(VerificationStatus.values());
        assertThat(VerificationStatusParam.toDomain(null)).isNull();
    }

    @Test
    void businessTypeParam_coversEveryType() {
        assertThat(Arrays.stream(BusinessTypeParam.values()).map(BusinessTypeParam::toDomain))
                .containsExactly(BusinessType.values());
        assertThat(BusinessTypeParam.toDomain(null)).isNull();
    }

    @Test
    void tradingRoleParam_isBuyerAndSeller() {
        assertThat(Arrays.stream(TradingRoleParam.values()).map(TradingRoleParam::toRole))
                .containsExactly(Role.BUYER, Role.SELLER);
        assertThat(TradingRoleParam.toRole(null)).isNull();
    }

    @Test
    void consentParams_coverEveryCodeAndScope() {
        assertThat(Arrays.stream(ConsentCodeParam.values()).map(param -> param.toDomain()))
                .containsExactly(ConsentCode.values());
        assertThat(ConsentCodeParam.toDomain(null)).isNull();
        assertThat(Arrays.stream(ConsentScopeTypeParam.values()).map(param -> param.toDomain()))
                .containsExactly(ConsentScopeType.values());
    }
}

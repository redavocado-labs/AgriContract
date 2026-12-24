package com.agricontract.contract.application.access;

import com.agricontract.contract.application.exception.UnauthorizedContractActionException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ContractActionTest {

    @ParameterizedTest
    @EnumSource(ContractAction.class)
    void adminInspectorAndNoRoleAreNeverAFallback(ContractAction action) {
        for (Set<String> roles : java.util.List.of(Set.<String>of(), Set.of("ADMIN"), Set.of("INSPECTOR"))) {
            assertThatThrownBy(() -> action.requireAllowed(roles))
                    .isInstanceOf(UnauthorizedContractActionException.class);
        }
    }

    @Test
    void operatorAndArbitratorDoNotStandInForEachOther() {
        assertThatCode(() -> ContractAction.RETRY_DEPOSIT_LOCK.requireAllowed(Set.of("OPERATOR")))
                .doesNotThrowAnyException();
        assertThatThrownBy(() -> ContractAction.RETRY_DEPOSIT_LOCK.requireAllowed(Set.of("ARBITRATOR")))
                .hasMessage("Only OPERATOR can retry a deposit lock.");
        assertThatCode(() -> ContractAction.RESOLVE_BREACH_CASE.requireAllowed(Set.of("ARBITRATOR")))
                .doesNotThrowAnyException();
        assertThatThrownBy(() -> ContractAction.RESOLVE_BREACH_CASE.requireAllowed(Set.of("OPERATOR")))
                .hasMessage("Only an ARBITRATOR can resolve a breach case.");
    }

    @Test
    void oneAllowedRoleAmongSeveralIsEnough() {
        assertThatCode(() -> ContractAction.OFFER_CONTRACT.requireAllowed(Set.of("SELLER", "BUYER")))
                .doesNotThrowAnyException();
        assertThatThrownBy(() -> ContractAction.OFFER_CONTRACT.requireAllowed(Set.of("SELLER")))
                .hasMessage("Only a BUYER can offer a contract.");
    }
}

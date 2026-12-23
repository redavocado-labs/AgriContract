package com.agricontract.contract.application.usecase;

import com.agricontract.contract.application.dto.ContractResponse;
import com.agricontract.contract.application.dto.PagedResult;
import com.agricontract.contract.domain.model.Contract;
import com.agricontract.contract.domain.model.vo.*;
import com.agricontract.contract.domain.repository.ContractFilter;
import com.agricontract.contract.domain.repository.ContractRepository;
import com.agricontract.contract.domain.repository.PageQuery;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ListContractsUseCaseTest {

    private static final ContractFilter MINE =
            new ContractFilter("buyer-1", null, null, null, null, null, null, null, null);

    private final ContractRepository contracts = mock(ContractRepository.class);
    private final ListContractsUseCase useCase = new ListContractsUseCase(contracts);

    @Test
    void theLastPageSaysSo() {
        PageQuery page2 = PageQuery.of(1, 10);
        when(contracts.find(MINE, page2)).thenReturn(List.of(contract("c-11")));
        when(contracts.count(MINE)).thenReturn(11L);

        PagedResult<ContractResponse> result = useCase.execute(MINE, page2);

        assertThat(result.content()).extracting(ContractResponse::contractId).containsExactly("c-11");
        assertThat(result.page()).isEqualTo(1);
        assertThat(result.size()).isEqualTo(10);
        assertThat(result.totalElements()).isEqualTo(11L);
        assertThat(result.totalPages()).isEqualTo(2);
        assertThat(result.first()).isFalse();
        assertThat(result.last()).isTrue();
        assertThat(result.empty()).isFalse();
    }

    @Test
    void noContractsIsOneEmptyPage() {
        PagedResult<ContractResponse> result = useCase.execute(MINE, PageQuery.of(0, 20));

        assertThat(result.content()).isEmpty();
        assertThat(result.totalElements()).isZero();
        assertThat(result.empty()).isTrue();
        assertThat(result.last()).isTrue();
    }

    @Test
    void aRangeThatEndsBeforeItStartsIsRefused_andABlankTextIsNoFilter() {
        Instant day = Instant.parse("2026-12-01T00:00:00Z");
        assertThatThrownBy(() -> new ContractFilter("buyer-1", null, null, null, null, null, day, day, null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(new ContractFilter("buyer-1", null, null, "  ", null, null, null, null, null)).isEqualTo(MINE);
    }

    private static Contract contract(String id) {
        return Contract.offer(new ContractId(id), "listing-1", "buyer-1", "seller-1", "Coffee", "Buyer Corp",
                "Seller Corp", "buyer@agricontract.test", "seller@agricontract.test",
                new ContractTerms(new Quantity(new BigDecimal("100"), "kg"), new Money(new BigDecimal("500000"), "VND"),
                        LocalDate.of(2027, 1, 30), new BigDecimal("0.30"), new BigDecimal("0.10"), "Grade A"));
    }
}

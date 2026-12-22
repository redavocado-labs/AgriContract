package com.agricontract.contract.infrastructure.web;

import static com.agricontract.contract.domain.model.terms.CoffeeTermsFixtures.input;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.agricontract.contract.application.dto.CoffeeContractView;
import com.agricontract.contract.application.dto.ReplacementView;
import com.agricontract.contract.application.usecase.ReplacementUseCases;
import com.agricontract.contract.domain.model.vo.ContractStatus;
import com.agricontract.contract.infrastructure.terms.JcsTermsCanonicalizer;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** POST /api/v1/contracts/{id}/replacement/propose (golden-flow-api proposeMutualReplacement, D128). */
class ReplacementEndpointTest {
    private static final String TERMS_JSON = "{\"agreedPrice\":\"96000.00\",\"buyerDepositRate\":0.05}";

    private final JcsTermsCanonicalizer canonicalizer = new JcsTermsCanonicalizer();
    private final ReplacementUseCases replacements = mock(ReplacementUseCases.class);
    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(new ReplacementController(replacements, canonicalizer))
            .setControllerAdvice(new GlobalExceptionHandler()).build();

    @Test
    void the201IsTheOfferedDraftWithReplacesContractIdSet() throws Exception {
        UUID old = UUID.randomUUID();
        String draftId = UUID.randomUUID().toString();
        CoffeeContractView draft = new CoffeeContractView(draftId, "listing-1", new BigDecimal("2000"), "buyer-1",
                "seller-1", ContractStatus.OFFERED, TERMS_JSON, "e".repeat(64))
                .withReplacement(new ReplacementView(old.toString(), null, null, null));
        when(replacements.propose(any())).thenReturn(new ReplacementUseCases.Result(draft, false));

        String body = "{\"listingId\":\"" + UUID.randomUUID() + "\",\"terms\":"
                + canonicalizer.canonicalInputJson(input()) + "}";
        mvc.perform(post("/api/v1/contracts/{id}/replacement/propose", old)
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON).content(body)
                        .principal(new UsernamePasswordAuthenticationToken("buyer-1", null,
                                List.of(new SimpleGrantedAuthority("ROLE_BUYER")))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.contractId").value(draftId))
                .andExpect(jsonPath("$.status").value("OFFERED"))
                .andExpect(jsonPath("$.replacesContractId").value(old.toString()));
    }
}

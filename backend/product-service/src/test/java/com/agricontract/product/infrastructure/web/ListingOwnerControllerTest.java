package com.agricontract.product.infrastructure.web;

import com.agricontract.product.application.dto.ListingOwnerResponse;
import com.agricontract.product.application.usecase.GetListingOwnerUseCase;
import com.agricontract.product.common.exception.ListingNotFoundException;
import com.agricontract.product.infrastructure.config.SecurityConfig;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// getListingOwnerInternal (D150, #836): service secret only, bare body, 404 for an unknown listing.
@WebMvcTest(ListingOwnerController.class)
@Import(SecurityConfig.class)
@TestPropertySource(properties = {"gateway.internal-secret=gw-secret", "service.internal-secret=svc-secret"})
class ListingOwnerControllerTest {

    private static final String LISTING = "0b3a9c1e-1111-4000-8000-000000000001";
    private static final String URL = "/internal/v1/listings/" + LISTING + "/owner";

    @Autowired private MockMvc mockMvc;
    @MockBean private GetListingOwnerUseCase useCase;

    @Test
    void withTheServiceSecret_is200_withTheContractBody() throws Exception {
        when(useCase.execute(LISTING)).thenReturn(new ListingOwnerResponse(LISTING,
                "6f1c2a5e-0000-4000-8000-000000000001"));

        String body = mockMvc.perform(get(URL).header("X-Internal-Secret", "svc-secret"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sellerOrganizationId").value("6f1c2a5e-0000-4000-8000-000000000001"))
                .andReturn().getResponse().getContentAsString();
        assertThat(new ObjectMapper().readTree(body).size()).isEqualTo(2);
    }

    @Test
    void withoutTheServiceSecret_is401_andAnUnknownListing404() throws Exception {
        mockMvc.perform(get(URL).header("X-Gateway-Secret", "gw-secret")
                        .header("X-User-Id", "buyer-1").header("X-User-Role", "BUYER"))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(useCase);

        when(useCase.execute(LISTING)).thenThrow(new ListingNotFoundException(LISTING));
        mockMvc.perform(get(URL).header("X-Internal-Secret", "svc-secret"))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("LISTING_NOT_FOUND"));
    }
}

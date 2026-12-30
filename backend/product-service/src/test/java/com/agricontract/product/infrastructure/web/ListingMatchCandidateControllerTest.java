package com.agricontract.product.infrastructure.web;

import com.agricontract.product.application.dto.CoffeeQualitySpecDto;
import com.agricontract.product.application.dto.MatchCandidate;
import com.agricontract.product.application.dto.MatchCandidatePage;
import com.agricontract.product.application.dto.MatchCandidateQuery;
import com.agricontract.product.application.usecase.FindListingMatchCandidatesUseCase;
import com.agricontract.product.domain.model.vo.CoffeeType;
import com.agricontract.product.domain.model.vo.EudrStatus;
import com.agricontract.product.infrastructure.config.SecurityConfig;
import com.agricontract.product.infrastructure.contract.FrozenSchemas;
import com.agricontract.product.testsupport.GoodsFixtures;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// findListingMatchCandidates (#835): service secret only, the contract's body, defaults and limits.
@WebMvcTest(ListingMatchCandidateController.class)
@Import(SecurityConfig.class)
@TestPropertySource(properties = {"gateway.internal-secret=gw-secret", "service.internal-secret=svc-secret"})
class ListingMatchCandidateControllerTest {

    private static final String URL = "/internal/v1/listings/match-candidates";
    private static final String LISTING = "0b3a9c1e-1111-4000-8000-000000000001";
    private static final String MINIMAL = """
            {"coffeeType":"ROBUSTA","quantityKg":1000.5,"requireEudrPass":false}""";

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @MockBean private FindListingMatchCandidatesUseCase useCase;

    private static MockHttpServletRequestBuilder body(String json) {
        return post(URL).header("X-Internal-Secret", "svc-secret").contentType(MediaType.APPLICATION_JSON)
                .content(json);
    }

    private static MatchCandidate candidate(CoffeeQualitySpecDto spec, String cover, LocalDate availableFrom) {
        return new MatchCandidate(LISTING, "2026-12-30T03:00:00.123456Z", "6f1c2a5e-0000-4000-8000-000000000001",
                "Ca phe Robusta", cover, spec, "52000.00", new BigDecimal("40000.000"), new BigDecimal("1000.000"),
                availableFrom, List.of("DAK_LAK"), EudrStatus.PENDING);
    }

    @Test
    void theAnswer_matchesTheContract_withAndWithoutTheNullableFields() throws Exception {
        when(useCase.execute(any())).thenReturn(new MatchCandidatePage(List.of(
                candidate(CoffeeQualitySpecDto.from(GoodsFixtures.robusta()), "https://cdn.test/1.jpg",
                        LocalDate.of(2026, 12, 1)),
                candidate(null, null, null)), 0, 200, true));

        JsonNode page = objectMapper.readTree(mockMvc.perform(body(MINIMAL)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());

        FrozenSchemas.assertApiSchema(FrozenSchemas.SUPPLEMENTARY_API, "MatchCandidatePage", page);
        assertThat(page.at("/content/0/askingUnitPrice").isTextual()).isTrue();
        assertThat(page.at("/content/0/estimatedAvailabilityDate").asText()).isEqualTo("2026-12-01");
    }

    @Test
    void pageAndSize_haveTheContractDefaults_andListingIdsStayNull() throws Exception {
        when(useCase.execute(any())).thenReturn(new MatchCandidatePage(List.of(), 0, 200, true));
        mockMvc.perform(body(MINIMAL)).andExpect(status().isOk());

        ArgumentCaptor<MatchCandidateQuery> query = ArgumentCaptor.forClass(MatchCandidateQuery.class);
        verify(useCase).execute(query.capture());
        assertThat(query.getValue()).isEqualTo(new MatchCandidateQuery(CoffeeType.ROBUSTA,
                new BigDecimal("1000.5"), false, null, 0, 200));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"quantityKg\":1,\"requireEudrPass\":false}",
            "{\"coffeeType\":\"LIBERICA\",\"quantityKg\":1,\"requireEudrPass\":false}",
            "{\"coffeeType\":\"ROBUSTA\",\"requireEudrPass\":false}",
            "{\"coffeeType\":\"ROBUSTA\",\"quantityKg\":0,\"requireEudrPass\":false}",
            "{\"coffeeType\":\"ROBUSTA\",\"quantityKg\":1}",
            "{\"coffeeType\":\"ROBUSTA\",\"quantityKg\":1,\"requireEudrPass\":false,\"page\":-1}",
            "{\"coffeeType\":\"ROBUSTA\",\"quantityKg\":1,\"requireEudrPass\":false,\"size\":0}",
            "{\"coffeeType\":\"ROBUSTA\",\"quantityKg\":1,\"requireEudrPass\":false,\"size\":501}",
            "{\"coffeeType\":\"ROBUSTA\",\"quantityKg\":1,\"requireEudrPass\":false,\"listingIds\":[\"x\"]}",
            "{\"coffeeType\":\"ROBUSTA\",\"quantityKg\":1,\"requireEudrPass\":false,\"listingIds\":[null]}",
            "{\"coffeeType\":\"ROBUSTA\",\"quantityKg\":1,\"requireEudrPass\":false,\"sellerId\":\"s\"}"
    })
    void aBodyOutsideTheContract_is400(String json) throws Exception {
        mockMvc.perform(body(json)).andExpect(status().isBadRequest());
        verifyNoInteractions(useCase);
    }

    @Test
    void moreThan200ListingIds_is400() throws Exception {
        String ids = IntStream.range(0, 201).mapToObj(i -> "\"" + UUID.randomUUID() + "\"")
                .collect(Collectors.joining(","));
        mockMvc.perform(body("{\"coffeeType\":\"ROBUSTA\",\"quantityKg\":1,\"requireEudrPass\":false,"
                + "\"listingIds\":[" + ids + "]}")).andExpect(status().isBadRequest());
        verifyNoInteractions(useCase);
    }

    @Test
    void withoutTheServiceSecret_is401() throws Exception {
        mockMvc.perform(post(URL).header("X-Gateway-Secret", "gw-secret").header("X-User-Id", "seller-1")
                        .header("X-User-Role", "SELLER").contentType(MediaType.APPLICATION_JSON).content(MINIMAL))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(useCase);
    }
}

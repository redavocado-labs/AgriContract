package com.agricontract.contract.infrastructure.web;

import com.agricontract.contract.application.usecase.ListActiveConsentStatementsUseCase;
import com.agricontract.contract.domain.model.consent.ConsentActionType;
import com.agricontract.contract.domain.model.terms.CanonicalTerms;
import com.agricontract.contract.infrastructure.consent.ConsentConfiguration;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.stream.StreamSupport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** #849: the statements of application.yml as the client reads them, through the real configuration and files. */
class ConsentStatementEndpointTest {

    private static final String PATH = "/api/v1/contracts/consent-statements";

    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        new ApplicationContextRunner().withInitializer(new ConfigDataApplicationContextInitializer())
                .withUserConfiguration(ConsentConfiguration.class)
                .withBean(ListActiveConsentStatementsUseCase.class)
                .run(context -> mvc = MockMvcBuilders.standaloneSetup(new ConsentStatementController(
                                context.getBean(ListActiveConsentStatementsUseCase.class)))
                        .setControllerAdvice(new GlobalExceptionHandler()).build());
    }

    @Test
    void everyActionHasItsStatement_withTheHashOfExactlyTheTextSent() throws Exception {
        JsonNode all = read(PATH, "BUYER");

        assertThat(all).allSatisfy(s -> {
            assertThat(s.path("code").asText())
                    .isEqualTo(s.path("actionType").asText() + "_AS_" + s.path("role").asText());
            assertThat(s.path("templateHash").asText()).isEqualTo(CanonicalTerms.sha256(s.path("text").asText()));
            assertThat(s.path("statementVersion").asText()).isNotBlank();
            assertThat(s.size()).isEqualTo(6);
        });
        assertThat(StreamSupport.stream(all.spliterator(), false).map(s -> s.path("actionType").asText()).distinct())
                .containsExactlyInAnyOrder(java.util.Arrays.stream(ConsentActionType.values()).map(Enum::name)
                        .toArray(String[]::new));
    }

    @Test
    void theFilterGivesTheActionOnly_andNothingForAnUnknownOne() throws Exception {
        JsonNode concede = read(PATH + "?action=CONCEDE_DISPUTE", "SELLER");

        assertThat(concede.findValuesAsText("role")).containsExactly("BUYER", "SELLER");
        assertThat(concede.findValuesAsText("statementVersion")).containsOnly("1.1");
        assertThat(read(PATH + "?action=NO_SUCH_ACTION", "ARBITRATOR")).isEmpty();
    }

    /** Consent audit §2: the sentences say what the system really does. */
    @Test
    void theCorrectedSentencesAreInForce() throws Exception {
        assertThat(read(PATH + "?action=CONFIRM_CLEAN_RECEIPT", "BUYER").findValuesAsText("text")).singleElement()
                .asString().contains("không báo lỗi lại trên AgriContract được");
        for (String action : List.of("CONTEST_MILESTONE_FLAG", "CONCEDE_DISPUTE", "SETTLE_DISPUTE")) {
            assertThat(read(PATH + "?action=" + action, "BUYER").findValuesAsText("text"))
                    .allSatisfy(text -> assertThat(text).contains("AgriContract không thu khoản phí này"));
        }
    }

    @Test
    void rolesThatGiveNoContractConsentAreRefused() throws Exception {
        for (String role : List.of("OPERATOR", "ADMIN", "INSPECTOR")) {
            mvc.perform(get(PATH).principal(as(role))).andExpect(status().isForbidden());
        }
    }

    private JsonNode read(String path, String role) throws Exception {
        return new ObjectMapper().readTree(mvc.perform(get(path).principal(as(role))).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private static UsernamePasswordAuthenticationToken as(String role) {
        return new UsernamePasswordAuthenticationToken("user", null, List.of(new SimpleGrantedAuthority("ROLE_" + role)));
    }
}

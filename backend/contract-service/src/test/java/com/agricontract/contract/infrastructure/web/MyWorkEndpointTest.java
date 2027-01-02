package com.agricontract.contract.infrastructure.web;

import com.agricontract.contract.application.dto.ContractReadViews.FileKind;
import com.agricontract.contract.application.dto.MyWorkViews;
import com.agricontract.contract.application.dto.MyWorkViews.FileRow;
import com.agricontract.contract.application.dto.PagedResult;
import com.agricontract.contract.application.usecase.ListMyContractTasksUseCase;
import com.agricontract.contract.application.usecase.ListMyDisputesUseCase;
import com.agricontract.contract.application.usecase.ListMyFilesUseCase;
import com.agricontract.contract.application.usecase.ListMyMilestonesUseCase;
import com.agricontract.contract.domain.model.consent.SignerRole;
import com.agricontract.contract.domain.model.milestone.EvidenceScanStatus;
import com.agricontract.contract.domain.model.milestone.MilestoneEvidenceFile;
import com.agricontract.contract.domain.repository.PageQuery;
import com.agricontract.contract.infrastructure.contract.FrozenSchemas;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class MyWorkEndpointTest {
    private final ListMyContractTasksUseCase tasks = mock(ListMyContractTasksUseCase.class);
    private final ListMyMilestonesUseCase milestones = mock(ListMyMilestonesUseCase.class);
    private final ListMyDisputesUseCase disputes = mock(ListMyDisputesUseCase.class);
    private final ListMyFilesUseCase files = mock(ListMyFilesUseCase.class);
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.standaloneSetup(new MyWorkController(tasks, milestones, disputes, files))
                .setControllerAdvice(new GlobalExceptionHandler()).build();
    }

    @Test
    void onlyAPartyHasAWorkList() throws Exception {
        for (String role : List.of("ADMIN", "OPERATOR", "ARBITRATOR", "INSPECTOR")) {
            for (String path : List.of("my-tasks", "my-milestones?from=2027-01-01&to=2027-01-31", "my-disputes",
                    "my-files")) {
                mvc.perform(get("/api/v1/contracts/" + path).principal(as(role))).andExpect(status().isForbidden());
            }
        }
        verifyNoInteractions(tasks, milestones, disputes, files);
    }

    @Test
    void theParametersReachTheUseCases_andABadOneIs400() throws Exception {
        when(tasks.execute("me")).thenReturn(new MyWorkViews.Tasks(List.of(), List.of(),
                new MyWorkViews.Counts(0, 0, 0, 0)));
        when(disputes.execute("me", true, 1, 5)).thenReturn(PagedResult.of(List.of(), PageQuery.of(1, 5), 0));
        mvc.perform(get("/api/v1/contracts/my-tasks").principal(as("SELLER"))).andExpect(status().isOk());
        mvc.perform(get("/api/v1/contracts/my-disputes?open=true&page=1&size=5").principal(as("BUYER")))
                .andExpect(status().isOk());
        mvc.perform(get("/api/v1/contracts/my-milestones?from=2027-01-01&to=2027-01-31&role=BUYER")
                .principal(as("BUYER"))).andExpect(status().isOk());
        verify(milestones).execute("me", LocalDate.of(2027, 1, 1), LocalDate.of(2027, 1, 31), SignerRole.BUYER);

        for (String bad : List.of("my-milestones", "my-milestones?from=2027-01-01",
                "my-milestones?from=x&to=2027-01-31", "my-milestones?from=1/1/27&to=1/2/27", "my-milestones?from=2027-01-01&to=2027-01-31&role=ADMIN",
                "my-disputes?open=maybe", "my-files?kind=OTHER", "my-files?q=", "my-files?q=" + "x".repeat(101))) {
            mvc.perform(get("/api/v1/contracts/" + bad).principal(as("BUYER"))).andExpect(status().isBadRequest());
        }
    }

    @Test
    void aFileRow_isTheContractFileRowPlusItsContract() throws Exception {
        FileRow row = new FileRow(new MilestoneEvidenceFile("6f1c2a52-90a4-4d47-9a43-3a3f0c1d2e4f",
                "7f1c2a52-90a4-4d47-9a43-3a3f0c1d2e4f", "8f1c2a52-90a4-4d47-9a43-3a3f0c1d2e4f", "s", SignerRole.SELLER,
                Instant.parse("2027-01-02T03:00:00Z"), EvidenceScanStatus.PROCESSING, "image/png", 10L), "Robusta");
        when(files.execute("me", "rob", FileKind.MILESTONE_EVIDENCE, 0, 20))
                .thenReturn(PagedResult.of(List.of(row), PageQuery.of(0, 20), 1));

        String body = mvc.perform(get("/api/v1/contracts/my-files?q=rob&kind=MILESTONE_EVIDENCE")
                .principal(as("BUYER"))).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();

        JsonNode page = new ObjectMapper().readTree(body);
        assertThat(page.fieldNames()).toIterable().containsExactlyInAnyOrder("content", "page", "size",
                "totalElements", "totalPages");
        com.fasterxml.jackson.databind.node.ObjectNode file = page.at("/content/0").deepCopy();
        assertThat(file.remove("contractId").asText()).isEqualTo("8f1c2a52-90a4-4d47-9a43-3a3f0c1d2e4f");
        assertThat(file.remove("productName").asText()).isEqualTo("Robusta");
        FrozenSchemas.assertApiSchema("openapi/golden-flow-api.yaml", "ContractFileRow", file);
    }

    private static UsernamePasswordAuthenticationToken as(String role) {
        return new UsernamePasswordAuthenticationToken("me", null,
                List.of(new SimpleGrantedAuthority("ROLE_" + role)));
    }
}

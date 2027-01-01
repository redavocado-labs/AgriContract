package com.agricontract.contract.infrastructure.web;

import com.agricontract.contract.application.dto.BreachCaseCommands;
import com.agricontract.contract.application.dto.ContractReadViews.CounterpartyContact;
import com.agricontract.contract.application.dto.ContractReadViews.FileKind;
import com.agricontract.contract.application.dto.ContractReadViews.TermsChange;
import com.agricontract.contract.application.dto.ContractReadViews.TermsRevisionView;
import com.agricontract.contract.application.dto.ContractReadViews.TimelineActor;
import com.agricontract.contract.application.dto.ContractReadViews.TimelineEntry;
import com.agricontract.contract.application.dto.ContractReadViews.TimelineType;
import com.agricontract.contract.application.exception.ContractNotFoundException;
import com.agricontract.contract.application.exception.UserServiceUnavailableException;
import com.agricontract.contract.application.usecase.GetCounterpartyContactUseCase;
import com.agricontract.contract.application.usecase.ListContractBreachCasesUseCase;
import com.agricontract.contract.application.usecase.ListContractFilesUseCase;
import com.agricontract.contract.application.usecase.ListContractTimelineUseCase;
import com.agricontract.contract.application.usecase.ListTermsRevisionsUseCase;
import com.agricontract.contract.domain.exception.ContractConflictException;
import com.agricontract.contract.domain.model.consent.SignerRole;
import com.agricontract.contract.domain.model.milestone.EvidenceScanStatus;
import com.agricontract.contract.domain.model.milestone.MilestoneEvidenceFile;
import com.agricontract.contract.domain.model.terms.VndAmount;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The roles, the bodies and the error codes of the read operations of one contract (#1052). */
class ContractReadEndpointTest {
    private static final UUID CONTRACT = UUID.randomUUID();
    private static final Instant AT = Instant.parse("2027-01-04T02:00:00Z");

    private final ListContractFilesUseCase files = mock(ListContractFilesUseCase.class);
    private final ListContractTimelineUseCase timeline = mock(ListContractTimelineUseCase.class);
    private final ListTermsRevisionsUseCase revisions = mock(ListTermsRevisionsUseCase.class);
    private final ListContractBreachCasesUseCase breachCases = mock(ListContractBreachCasesUseCase.class);
    private final GetCounterpartyContactUseCase contact = mock(GetCounterpartyContactUseCase.class);
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.standaloneSetup(new ContractReadController(files, timeline, revisions, breachCases,
                contact)).setControllerAdvice(new GlobalExceptionHandler()).build();
    }

    @Test
    void aRoleTheOperationDoesNotName_is403_beforeTheUseCase_withNoFallback() throws Exception {
        Map<String, List<String>> refused = Map.of(
                "files", List.of("OPERATOR", "ADMIN", "INSPECTOR"),
                "timeline", List.of("ADMIN", "INSPECTOR"),
                "breach-cases", List.of("ADMIN", "INSPECTOR"),
                "terms-revisions", List.of("ARBITRATOR", "OPERATOR", "ADMIN", "INSPECTOR"),
                "counterparty-contact", List.of("ARBITRATOR", "OPERATOR", "ADMIN", "INSPECTOR"));
        for (var operation : refused.entrySet()) {
            for (String role : operation.getValue()) {
                read(operation.getKey(), role).andExpect(status().isForbidden())
                        .andExpect(jsonPath("$.code").value("FORBIDDEN"));
            }
        }
        verifyNoInteractions(files, timeline, revisions, breachCases, contact);
    }

    @Test
    void theFiles_andTheKindFilter() throws Exception {
        when(files.execute(CONTRACT.toString(), FileKind.MILESTONE_EVIDENCE, "user-1", Set.of("ARBITRATOR")))
                .thenReturn(List.of(new MilestoneEvidenceFile("f-1", "m-1", CONTRACT.toString(), "s", SignerRole.SELLER,
                        AT, EvidenceScanStatus.READY, "image/jpeg", 12L)));

        read("files?kind=MILESTONE_EVIDENCE", "ARBITRATOR").andExpect(status().isOk()).andExpect(content().json("""
                [{"fileId":"f-1","kind":"MILESTONE_EVIDENCE","milestoneId":"m-1",
                  "fileName":"milestone-evidence-f-1.jpg","contentType":"image/jpeg","sizeBytes":12,
                  "status":"READY","createdAt":"2027-01-04T02:00:00Z"}]""", true));
        read("files?kind=OTHER", "BUYER").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));
    }

    @Test
    void theTimeline_andTheRevisions_writeEveryKey() throws Exception {
        when(timeline.execute(CONTRACT.toString(), "user-1", Set.of("BUYER"))).thenReturn(List.of(
                new TimelineEntry(AT, TimelineType.OFFERED, TimelineActor.BUYER, null, null),
                new TimelineEntry(AT, TimelineType.MILESTONE_FUNDED, TimelineActor.SYSTEM, 1,
                        VndAmount.parse("902500000.00"))));
        read("timeline", "BUYER").andExpect(status().isOk()).andExpect(content().json("""
                [{"at":"2027-01-04T02:00:00Z","type":"OFFERED","actor":"BUYER","milestoneIndex":null,"amount":null},
                 {"at":"2027-01-04T02:00:00Z","type":"MILESTONE_FUNDED","actor":"SYSTEM","milestoneIndex":1,
                  "amount":"902500000.00"}]""", true));

        when(revisions.execute(CONTRACT.toString(), "user-1", Set.of("SELLER"))).thenReturn(List.of(
                new TermsRevisionView(AT, SignerRole.SELLER, List.of(new TermsChange("/graceDays", null, "2")))));
        read("terms-revisions", "SELLER").andExpect(status().isOk()).andExpect(content().json("""
                [{"revisedAt":"2027-01-04T02:00:00Z","revisedBy":"SELLER",
                  "changes":[{"field":"/graceDays","from":null,"to":"2"}]}]""", true));
    }

    @Test
    void theBreachCases_usePageAndSize_withTheirDefaults() throws Exception {
        when(breachCases.execute(CONTRACT.toString(), 0, 20, "user-1", Set.of("OPERATOR")))
                .thenReturn(new BreachCaseCommands.BreachCasePageView(List.of(), 0, 20, 0, 0));
        read("breach-cases", "OPERATOR").andExpect(status().isOk()).andExpect(content().json("""
                {"content":[],"page":0,"size":20,"totalElements":0,"totalPages":0}""", true));
    }

    @Test
    void theContact_isNeverCached_andItsRefusalsKeepTheirCodes() throws Exception {
        when(contact.execute(CONTRACT.toString(), "user-1", Set.of("BUYER")))
                .thenReturn(new CounterpartyContact("HTX", "0901234567", null))
                .thenThrow(new ContractNotFoundException(CONTRACT.toString()))
                .thenThrow(new ContractConflictException(ContractConflictException.NOT_ACTIVE, "x"))
                .thenThrow(new UserServiceUnavailableException("down", null));

        read("counterparty-contact", "BUYER").andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store")).andExpect(content().json("""
                {"organizationName":"HTX","phone":"0901234567","address":null}""", true));
        read("counterparty-contact", "BUYER").andExpect(status().isNotFound());
        read("counterparty-contact", "BUYER").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONTRACT_NOT_ACTIVE"));
        read("counterparty-contact", "BUYER").andExpect(status().isServiceUnavailable());
    }

    private ResultActions read(String operation, String role) throws Exception {
        return mvc.perform(get("/api/v1/contracts/" + CONTRACT + "/" + operation)
                .principal(new UsernamePasswordAuthenticationToken("user-1", null,
                        List.of(new SimpleGrantedAuthority("ROLE_" + role)))));
    }
}

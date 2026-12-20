package com.agricontract.product.infrastructure.web;

import com.agricontract.product.application.dto.PlotFileContent;
import com.agricontract.product.application.usecase.DownloadPlotReviewFileUseCase;
import com.agricontract.product.common.exception.PlotFileNotReadyException;
import com.agricontract.product.domain.model.vo.PlotReviewReason;
import java.io.ByteArrayInputStream;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import com.agricontract.product.application.dto.DecidePlotReviewRequest;
import com.agricontract.product.application.dto.PlotReviewPage;
import com.agricontract.product.application.usecase.DecidePlotReviewUseCase;
import com.agricontract.product.application.usecase.GetPlotReviewUseCase;
import com.agricontract.product.application.usecase.ListPlotReviewsUseCase;
import com.agricontract.product.common.exception.PlotReviewClosedException;
import com.agricontract.product.common.exception.PlotReviewNotFoundException;
import com.agricontract.product.domain.model.vo.PlotReviewDecisionType;
import com.agricontract.product.domain.model.vo.PlotReviewStatus;
import com.agricontract.product.domain.repository.PageQuery;
import com.agricontract.product.infrastructure.config.SecurityConfig;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.EnumSet;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Boundary of the UC12 Operator API: OPERATOR only, Operator from the principal, Idempotency-Key required. */
@WebMvcTest(AdminPlotReviewController.class)
@Import(SecurityConfig.class)
@TestPropertySource(properties = {"gateway.internal-secret=gw-secret", "service.internal-secret=svc-secret"})
class AdminPlotReviewControllerTest {

    private static final String REVIEW = "7b0e8f52-6f34-4b0e-9d0a-0d6f4c3f3a11";
    private static final String DECISION = """
            {"decision":"REQUEST_EVIDENCE","note":"Please upload the extract"}""";

    @Autowired private MockMvc mockMvc;
    @MockBean private ListPlotReviewsUseCase listPlotReviewsUseCase;
    @MockBean private GetPlotReviewUseCase getPlotReviewUseCase;
    @MockBean private DecidePlotReviewUseCase decidePlotReviewUseCase;
    @MockBean private DownloadPlotReviewFileUseCase downloadPlotReviewFileUseCase;

    private static MockHttpServletRequestBuilder as(String role, MockHttpServletRequestBuilder request) {
        return request.header("X-Gateway-Secret", "gw-secret")
                .header("X-User-Id", "operator-1").header("X-User-Role", "default-roles-agricontract," + role);
    }

    private static MockHttpServletRequestBuilder decision(String body) {
        return as("OPERATOR", post("/api/v1/admin/plot-reviews/" + REVIEW + "/decision"))
                .header("Idempotency-Key", "key-1").contentType(MediaType.APPLICATION_JSON).content(body);
    }

    @Test
    void list_defaultsToTheOpenStatuses() throws Exception {
        when(listPlotReviewsUseCase.execute(any(), any(), any(), any())).thenReturn(new PlotReviewPage(List.of(), 0, 20, 0, 0));

        mockMvc.perform(as("OPERATOR", get("/api/v1/admin/plot-reviews")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(0));

        verify(listPlotReviewsUseCase).execute(EnumSet.of(PlotReviewStatus.OPEN, PlotReviewStatus.NEEDS_EVIDENCE),
                null, null, PageQuery.of(0, 20));
    }

    @Test
    void list_takesACommaSeparatedStatusFilter() throws Exception {
        when(listPlotReviewsUseCase.execute(any(), any(), any(), any())).thenReturn(new PlotReviewPage(List.of(), 1, 5, 0, 0));

        mockMvc.perform(as("OPERATOR", get("/api/v1/admin/plot-reviews?status=ACCEPTED,RISK_CONFIRMED&page=1&size=5")))
                .andExpect(status().isOk());

        verify(listPlotReviewsUseCase).execute(EnumSet.of(PlotReviewStatus.ACCEPTED, PlotReviewStatus.RISK_CONFIRMED),
                null, null, PageQuery.of(1, 5));
    }

    @Test
    void unknownStatusOrSizeOutOfRange_is400() throws Exception {
        mockMvc.perform(as("OPERATOR", get("/api/v1/admin/plot-reviews?status=CLOSED")))
                .andExpect(status().isBadRequest());
        mockMvc.perform(as("OPERATOR", get("/api/v1/admin/plot-reviews?size=101")))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(listPlotReviewsUseCase);
    }

    @Test
    void otherRoles_are403_withNoAdminFallback() throws Exception {
        for (String role : List.of("ADMIN", "SELLER", "ARBITRATOR")) {
            mockMvc.perform(as(role, get("/api/v1/admin/plot-reviews"))).andExpect(status().isForbidden());
            mockMvc.perform(as(role, post("/api/v1/admin/plot-reviews/" + REVIEW + "/decision"))
                            .header("Idempotency-Key", "k").contentType(MediaType.APPLICATION_JSON).content(DECISION))
                    .andExpect(status().isForbidden());
        }
        verifyNoInteractions(listPlotReviewsUseCase, decidePlotReviewUseCase);
    }

    @Test
    void decision_takesTheOperatorFromThePrincipal() throws Exception {
        mockMvc.perform(decision(DECISION)).andExpect(status().isOk());

        verify(decidePlotReviewUseCase).execute(REVIEW, "operator-1", "key-1",
                new DecidePlotReviewRequest(PlotReviewDecisionType.REQUEST_EVIDENCE, "Please upload the extract"));
    }

    @Test
    void decision_withoutIdempotencyKey_is400() throws Exception {
        mockMvc.perform(as("OPERATOR", post("/api/v1/admin/plot-reviews/" + REVIEW + "/decision"))
                        .contentType(MediaType.APPLICATION_JSON).content(DECISION))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(decidePlotReviewUseCase);
    }

    @Test
    void decision_withoutNoteOrWithAnUnknownDecision_is400() throws Exception {
        mockMvc.perform(decision("{\"decision\":\"ACCEPT\"}")).andExpect(status().isBadRequest());
        mockMvc.perform(decision("{\"decision\":\"ACCEPT\",\"note\":\" \"}")).andExpect(status().isBadRequest());
        mockMvc.perform(decision("{\"decision\":\"DELETE\",\"note\":\"x\"}")).andExpect(status().isBadRequest());
        mockMvc.perform(decision("{\"decision\":\"ACCEPT\",\"note\":\"" + "x".repeat(1001) + "\"}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(decidePlotReviewUseCase);
    }

    @Test
    void closedReview_is409PlotReviewClosed_andUnknownReview_is404() throws Exception {
        when(decidePlotReviewUseCase.execute(eq(REVIEW), any(), any(), any()))
                .thenThrow(new PlotReviewClosedException(REVIEW, "ACCEPTED"));
        when(getPlotReviewUseCase.execute(REVIEW)).thenThrow(new PlotReviewNotFoundException(REVIEW));

        mockMvc.perform(decision(DECISION))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PLOT_REVIEW_CLOSED"));
        mockMvc.perform(as("OPERATOR", get("/api/v1/admin/plot-reviews/" + REVIEW)))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("PLOT_REVIEW_NOT_FOUND"));
    }

    // #901: only reviews with this reason
    @Test
    void list_takesAReasonFilter() throws Exception {
        when(listPlotReviewsUseCase.execute(any(), any(), any(), any())).thenReturn(new PlotReviewPage(List.of(), 0, 20, 0, 0));

        mockMvc.perform(as("OPERATOR", get("/api/v1/admin/plot-reviews?reason=FOREST_RISK")))
                .andExpect(status().isOk());
        mockMvc.perform(as("OPERATOR", get("/api/v1/admin/plot-reviews?reason=NOT_A_REASON")))
                .andExpect(status().isBadRequest());

        verify(listPlotReviewsUseCase).execute(EnumSet.of(PlotReviewStatus.OPEN, PlotReviewStatus.NEEDS_EVIDENCE),
                PlotReviewReason.FOREST_RISK, null, PageQuery.of(0, 20));
    }

    // #901 Q8: household label or seller id contains q; ADMIN gets no fallback
    @Test
    void list_takesAQFilter_operatorOnly() throws Exception {
        when(listPlotReviewsUseCase.execute(any(), any(), any(), any())).thenReturn(new PlotReviewPage(List.of(), 0, 20, 0, 0));

        mockMvc.perform(as("OPERATOR", get("/api/v1/admin/plot-reviews?q=Ho_A")))
                .andExpect(status().isOk());
        mockMvc.perform(as("OPERATOR", get("/api/v1/admin/plot-reviews?q=" + "x".repeat(101))))
                .andExpect(status().isBadRequest());
        mockMvc.perform(as("ADMIN", get("/api/v1/admin/plot-reviews?q=Ho")))
                .andExpect(status().isForbidden());

        verify(listPlotReviewsUseCase).execute(EnumSet.of(PlotReviewStatus.OPEN, PlotReviewStatus.NEEDS_EVIDENCE),
                null, "Ho_A", PageQuery.of(0, 20));
    }

    // #901: downloadPlotReviewFile streams the file with private headers; OPERATOR only
    @Test
    void downloadFile_streamsWithPrivateHeaders_operatorOnly() throws Exception {
        byte[] pdf = "%PDF-1.4".getBytes();
        when(downloadPlotReviewFileUseCase.execute(REVIEW, "file-1")).thenReturn(new PlotFileContent(
                "cadastral-extract-file-1.pdf", "application/pdf", pdf.length, new ByteArrayInputStream(pdf)));

        mockMvc.perform(as("OPERATOR", get("/api/v1/admin/plot-reviews/" + REVIEW + "/files/file-1")))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", "application/pdf"))
                .andExpect(header().string("Content-Disposition",
                        "attachment; filename=\"cadastral-extract-file-1.pdf\""))
                .andExpect(header().string("Cache-Control", "private, no-store"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(content().bytes(pdf));
        mockMvc.perform(as("SELLER", get("/api/v1/admin/plot-reviews/" + REVIEW + "/files/file-1")))
                .andExpect(status().isForbidden());

        when(downloadPlotReviewFileUseCase.execute(REVIEW, "file-2"))
                .thenThrow(PlotFileNotReadyException.scanning());
        mockMvc.perform(as("OPERATOR", get("/api/v1/admin/plot-reviews/" + REVIEW + "/files/file-2")))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("FILE_NOT_READY"));
    }
}

package com.agricontract.product.infrastructure.web;

import com.agricontract.product.application.dto.MyPlotDetail;
import com.agricontract.product.application.dto.PlotFileContent;
import com.agricontract.product.application.dto.PlotFileRow;
import com.agricontract.product.application.dto.PlotImportPreview;
import com.agricontract.product.application.usecase.DownloadMyPlotFileUseCase;
import com.agricontract.product.application.usecase.GetMyPlotUseCase;
import com.agricontract.product.application.usecase.ListMyPlotFilesUseCase;
import com.agricontract.product.application.usecase.PreviewPlotImportUseCase;
import com.agricontract.product.common.exception.NotPlotOwnerException;
import com.agricontract.product.common.exception.PlotFileNotReadyException;
import com.agricontract.product.domain.model.vo.GeoRiskLevel;
import com.agricontract.product.domain.model.vo.GeoVerificationStatus;
import com.agricontract.product.domain.model.vo.ListingStatus;
import com.agricontract.product.domain.model.vo.PlotFileKind;
import java.io.ByteArrayInputStream;
import java.util.Map;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.mockito.Mockito.never;
import com.agricontract.product.common.exception.NoPlacemarkImportedException;
import com.agricontract.product.application.dto.AddPlotRequest;
import com.agricontract.product.application.dto.PlotImportResult;
import com.agricontract.product.application.dto.PlotRegistryItem;
import com.agricontract.product.application.dto.PlotRegistryPage;
import com.agricontract.product.application.dto.PlotResponse;
import com.agricontract.product.application.dto.UpdatePlotPinRequest;
import com.agricontract.product.application.usecase.AddPlotManuallyUseCase;
import com.agricontract.product.application.usecase.DeletePlotUseCase;
import com.agricontract.product.application.usecase.ImportPlotsFromKmlUseCase;
import com.agricontract.product.application.usecase.ListMyPlotsUseCase;
import com.agricontract.product.application.usecase.UpdatePlotUseCase;
import com.agricontract.product.common.exception.PlotLabelExistsException;
import com.agricontract.product.common.exception.PlotNotFoundException;
import com.agricontract.product.common.exception.PlotUnderReviewException;
import com.agricontract.product.application.usecase.SubmitFieldPhotoUseCase;
import com.agricontract.product.application.usecase.UploadCadastralExtractUseCase;
import com.agricontract.product.domain.model.PlotRegistryEntry;
import com.agricontract.product.domain.model.PlotReview;
import com.agricontract.product.domain.model.vo.PlotReviewDecisionType;
import com.agricontract.product.domain.model.vo.PlotReviewFindings;
import com.agricontract.product.domain.model.vo.PlotReviewId;
import com.agricontract.product.domain.model.vo.ForestBaselineAssessment;
import com.agricontract.product.domain.model.vo.PlotReviewStatus;
import com.agricontract.product.domain.model.vo.PlotSource;
import com.agricontract.product.domain.model.vo.Province;
import com.agricontract.product.domain.model.vo.RegistryEntryId;
import com.agricontract.product.domain.repository.PageQuery;
import com.agricontract.product.domain.repository.PlotFilter;
import com.agricontract.product.domain.service.PlotGeometries;
import com.agricontract.product.infrastructure.config.SecurityConfig;
import com.agricontract.product.infrastructure.contract.FrozenSchemas;
import com.agricontract.product.testsupport.PlotFixtures;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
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
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Boundary of registerPlot: SELLER only, owner from the authenticated principal (never a raw header),
 * Idempotency-Key required, JSON manual pin vs KML by Content-Type, malformed input is 400 not 500.
 */
@WebMvcTest(PlotController.class)
@Import(SecurityConfig.class)
@TestPropertySource(properties = {"gateway.internal-secret=gw-secret", "service.internal-secret=svc-secret"})
class PlotControllerTest {

    private static final String PIN = """
            {"householdLabel":"Ho A","latitude":12.666789,"longitude":108.050123,"areaHectares":1.5,
             "accuracyMeters":8.5,"declaredProvince":"DAK_LAK"}""";
    private static final String KML_BODY = "<kml><Document/></kml>";

    @Autowired private MockMvc mockMvc;
    @MockBean private AddPlotManuallyUseCase addPlotManuallyUseCase;
    @MockBean private ImportPlotsFromKmlUseCase importPlotsFromKmlUseCase;
    @MockBean private ListMyPlotsUseCase listMyPlotsUseCase;
    @MockBean private UpdatePlotUseCase updatePlotUseCase;
    @MockBean private DeletePlotUseCase deletePlotUseCase;
    @MockBean private UploadCadastralExtractUseCase uploadCadastralExtractUseCase;
    @MockBean private SubmitFieldPhotoUseCase submitFieldPhotoUseCase;
    @MockBean private GetMyPlotUseCase getMyPlotUseCase;
    @MockBean private ListMyPlotFilesUseCase listMyPlotFilesUseCase;
    @MockBean private DownloadMyPlotFileUseCase downloadMyPlotFileUseCase;
    @MockBean private PreviewPlotImportUseCase previewPlotImportUseCase;
    @Autowired private ObjectMapper objectMapper;

    private static MockHttpServletRequestBuilder asSeller(MockHttpServletRequestBuilder request) {
        return request.header("X-Gateway-Secret", "gw-secret")
                .header("X-User-Id", "seller-1").header("X-User-Role", "default-roles-agricontract,SELLER")
                .header("Idempotency-Key", "key-1");
    }

    private static PlotResponse plot() {
        return PlotResponse.from(PlotRegistryEntry.register(new RegistryEntryId("plot-1"), "seller-1", "Ho A",
                PlotFixtures.point(), PlotSource.MANUAL_PIN, new BigDecimal("8.5"), Province.DAK_LAK,
                Instant.parse("2026-10-24T03:00:00Z")));
    }

    // ---------- manual pin ----------

    @Test
    void manualPin_new_is201_ownerFromPrincipal() throws Exception {
        when(addPlotManuallyUseCase.execute(any(), any(), any())).thenReturn(plot());

        mockMvc.perform(asSeller(post("/api/v1/plots")).contentType(MediaType.APPLICATION_JSON).content(PIN))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.registryEntryId").value("plot-1"))
                .andExpect(jsonPath("$.geometryType").value("POINT"))
                .andExpect(jsonPath("$.geoVerificationStatus").value("PENDING"));

        ArgumentCaptor<AddPlotRequest> request = ArgumentCaptor.forClass(AddPlotRequest.class);
        verify(addPlotManuallyUseCase).execute(eq("seller-1"), eq("key-1"), request.capture());
        assertThat(request.getValue().declaredProvince()).isEqualTo(Province.DAK_LAK);
        assertThat(request.getValue().accuracyMeters()).isEqualByComparingTo("8.5");
    }

    @Test
    void manualPin_householdTheSellerAlreadyHas_is409PlotLabelExists() throws Exception {
        when(addPlotManuallyUseCase.execute(any(), any(), any())).thenThrow(new PlotLabelExistsException("Ho A"));

        mockMvc.perform(asSeller(post("/api/v1/plots")).contentType(MediaType.APPLICATION_JSON).content(PIN))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PLOT_LABEL_EXISTS"));
    }

    @Test
    void manualPin_clientCannotChooseGeometryTypeOrSource() throws Exception {
        String withType = PIN.replace("\"declaredProvince\"", "\"geometryType\":\"POLYGON\",\"declaredProvince\"");

        mockMvc.perform(asSeller(post("/api/v1/plots")).contentType(MediaType.APPLICATION_JSON).content(withType))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(addPlotManuallyUseCase);
    }

    @Test
    void manualPin_unknownProvinceOrMissingArea_is400() throws Exception {
        mockMvc.perform(asSeller(post("/api/v1/plots")).contentType(MediaType.APPLICATION_JSON)
                        .content(PIN.replace("DAK_LAK", "DAKLAK")))
                .andExpect(status().isBadRequest());
        mockMvc.perform(asSeller(post("/api/v1/plots")).contentType(MediaType.APPLICATION_JSON)
                        .content(PIN.replace("\"areaHectares\":1.5,", "")))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(addPlotManuallyUseCase);
    }

    @Test
    void geometryRejectedByTheDomain_is400() throws Exception {
        when(addPlotManuallyUseCase.execute(any(), any(), any()))
                .thenThrow(new IllegalArgumentException("Coordinate is outside Viet Nam"));

        mockMvc.perform(asSeller(post("/api/v1/plots")).contentType(MediaType.APPLICATION_JSON).content(PIN))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Coordinate is outside Viet Nam"));
    }

    @Test
    void withoutIdempotencyKey_is400() throws Exception {
        mockMvc.perform(post("/api/v1/plots").header("X-Gateway-Secret", "gw-secret")
                        .header("X-User-Id", "seller-1").header("X-User-Role", "SELLER")
                        .contentType(MediaType.APPLICATION_JSON).content(PIN))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(addPlotManuallyUseCase);
    }

    // ---------- who may register ----------

    @Test
    void buyer_isForbidden() throws Exception {
        mockMvc.perform(post("/api/v1/plots").header("X-Gateway-Secret", "gw-secret")
                        .header("X-User-Id", "buyer-1").header("X-User-Role", "BUYER").header("Idempotency-Key", "k")
                        .contentType(MediaType.APPLICATION_JSON).content(PIN))
                .andExpect(status().isForbidden());
        verifyNoInteractions(addPlotManuallyUseCase);
    }

    @Test
    void internalSecretWithAForgedSellerId_isForbidden() throws Exception {
        // no principal behind the service secret, so a header naming a seller must not create plots for them
        mockMvc.perform(post("/api/v1/plots").header("X-Internal-Secret", "svc-secret")
                        .header("X-User-Id", "seller-1").header("X-User-Role", "SELLER").header("Idempotency-Key", "k")
                        .contentType(MediaType.APPLICATION_JSON).content(PIN))
                .andExpect(status().isForbidden());
        verifyNoInteractions(addPlotManuallyUseCase);
    }

    @Test
    void withoutGatewaySecret_isForbidden() throws Exception {
        mockMvc.perform(post("/api/v1/plots").header("X-User-Id", "seller-1").header("X-User-Role", "SELLER")
                        .header("Idempotency-Key", "k").contentType(MediaType.APPLICATION_JSON).content(PIN))
                .andExpect(status().isForbidden());
        verifyNoInteractions(addPlotManuallyUseCase);
    }

    // ---------- KML ----------

    @Test
    void kml_newHouseholds_is201_withRejectedPlacemarksListed() throws Exception {
        when(importPlotsFromKmlUseCase.execute(eq("seller-1"), any(), any(), eq(Province.GIA_LAI))).thenReturn(
                new PlotImportResult(List.of(plot()),
                        List.of(new PlotImportResult.Rejection("Ho X", "Invalid polygon: Self-intersection"))));

        mockMvc.perform(asSeller(post("/api/v1/plots")).param("declaredProvince", "GIA_LAI")
                        .contentType(PlotController.KML).content(KML_BODY))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.created[0].registryEntryId").value("plot-1"))
                .andExpect(jsonPath("$.updated").doesNotExist())
                .andExpect(jsonPath("$.rejected[0].placemark").value("Ho X"));

        ArgumentCaptor<byte[]> body = ArgumentCaptor.forClass(byte[].class);
        verify(importPlotsFromKmlUseCase).execute(eq("seller-1"), eq("key-1"), body.capture(), eq(Province.GIA_LAI));
        assertThat(new String(body.getValue(), StandardCharsets.UTF_8)).isEqualTo(KML_BODY);
    }

    @Test
    void kml_nothingRegistered_is400NoPlacemarkImported() throws Exception {
        when(importPlotsFromKmlUseCase.execute(any(), any(), any(), any()))
                .thenThrow(new NoPlacemarkImportedException("Ho X: bad"));

        mockMvc.perform(asSeller(post("/api/v1/plots")).param("declaredProvince", "DAK_LAK")
                        .contentType(PlotController.KML).content(KML_BODY))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("NO_PLACEMARK_IMPORTED"))
                .andExpect(jsonPath("$.message").value("No placemark could be imported. Ho X: bad"));
    }

    @Test
    void kml_withoutOrWithBadProvince_is400() throws Exception {
        mockMvc.perform(asSeller(post("/api/v1/plots")).contentType(PlotController.KML).content(KML_BODY))
                .andExpect(status().isBadRequest());
        mockMvc.perform(asSeller(post("/api/v1/plots")).param("declaredProvince", "SAI_GON")
                        .contentType(PlotController.KML).content(KML_BODY))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(importPlotsFromKmlUseCase);
    }

    @Test
    void kml_over5Mb_is400_withoutCallingTheUseCase() throws Exception {
        byte[] big = new byte[PlotController.MAX_KML_BYTES + 1];

        mockMvc.perform(asSeller(post("/api/v1/plots")).param("declaredProvince", "DAK_LAK")
                        .contentType(PlotController.KML).content(big))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(importPlotsFromKmlUseCase);
    }

    @Test
    void otherContentType_is415() throws Exception {
        mockMvc.perform(asSeller(post("/api/v1/plots")).contentType(MediaType.TEXT_PLAIN).content("x"))
                .andExpect(status().isUnsupportedMediaType());
    }

    // ---------- listMyPlots ----------

    private static PlotRegistryPage onePage() {
        PlotRegistryEntry polygon = PlotRegistryEntry.register(
                new RegistryEntryId("5b1e2c3d-4f5a-4b6c-8d7e-9f0a1b2c3d4e"), "seller-1", "Ho B",
                PlotGeometries.polygon(List.of(new double[]{108.05, 12.66}, new double[]{108.05, 12.6615},
                        new double[]{108.0515, 12.6615}, new double[]{108.0515, 12.66},
                        new double[]{108.05, 12.66}), List.of()),
                PlotSource.KML_IMPORT, null, Province.DAK_LAK, Instant.parse("2026-10-25T03:00:00Z"));
        polygon.recordGeoCheck(new ForestBaselineAssessment("jrc-2020", List.of()),
                Instant.parse("2026-10-25T04:00:00Z"));
        PlotRegistryEntry point = PlotRegistryEntry.register(
                new RegistryEntryId("6c2f3d4e-5a6b-4c7d-9e8f-0a1b2c3d4e5f"), "seller-1", "Ho A",
                PlotFixtures.point(), PlotSource.MANUAL_PIN, new BigDecimal("8.5"), Province.DAK_LAK,
                Instant.parse("2026-10-24T03:00:00Z"));
        // the polygon had a review the Operator asked evidence for; the point never had one
        PlotReview review = PlotReview.open(new PlotReviewId("0d9c8b7a-6f5e-4d3c-8b2a-1f0e9d8c7b6a"),
                polygon.getRegistryEntryId(), polygon.shape(), PlotReviewFindings.forestRisk(),
                Instant.parse("2026-10-25T05:00:00Z"));
        review.decide(PlotReviewDecisionType.REQUEST_EVIDENCE, "Please upload the extract",
                "1a2b3c4d-5e6f-4a7b-8c9d-0e1f2a3b4c5d", Instant.parse("2026-10-26T05:00:00Z"));
        return new PlotRegistryPage(List.of(PlotRegistryItem.from(polygon, review), PlotRegistryItem.from(point, null)),
                0, 20, 2, 1);
    }

    @Test
    void listMyPlots_isFrozenPlotRegistryPage_withoutGeometry_ownerFromPrincipal() throws Exception {
        when(listMyPlotsUseCase.execute(any(), any(), any())).thenReturn(onePage());

        // a sellerId in the query cannot widen the read: the owner is always the authenticated principal
        String body = mockMvc.perform(asSeller(get("/api/v1/plots")).param("sellerId", "seller-2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].geometryType").value("POLYGON"))
                .andExpect(jsonPath("$.content[0].geoRiskLevel").value("LOW_RISK"))
                .andExpect(jsonPath("$.content[0].provinceMismatch").value(false))
                .andExpect(jsonPath("$.content[1].geoVerificationStatus").value("PENDING"))
                // D110: a POINT entry shows the area its seller declared
                .andExpect(jsonPath("$.content[1].areaHectares").value(1.5))
                .andExpect(jsonPath("$.content[0].review.status").value("NEEDS_EVIDENCE"))
                .andExpect(jsonPath("$.content[0].review.reasons[0]").value("FOREST_RISK"))
                .andExpect(jsonPath("$.content[0].review.note").value("Please upload the extract"))
                .andExpect(jsonPath("$.content[1].review").value(nullValue()))
                .andReturn().getResponse().getContentAsString();

        JsonNode page = objectMapper.readTree(body);
        FrozenSchemas.assertApiSchema(FrozenSchemas.SUPPLEMENTARY_API, "PlotRegistryPage", page);
        for (JsonNode item : page.get("content")) {
            assertThat(item.has("geometryWkt")).isFalse();
            assertThat(item.has("geometryHash")).isFalse();
            assertThat(item.has("sellerId")).isFalse();
        }
        verify(listMyPlotsUseCase).execute("seller-1", PlotFilter.NONE, PageQuery.of(0, 20));
    }

    @Test
    void listMyPlots_pagingWithinBounds_isPassedThrough() throws Exception {
        when(listMyPlotsUseCase.execute(any(), any(), any())).thenReturn(new PlotRegistryPage(List.of(), 10000, 100, 0, 0));

        mockMvc.perform(asSeller(get("/api/v1/plots")).param("page", "10000").param("size", "100"))
                .andExpect(status().isOk());
        verify(listMyPlotsUseCase).execute("seller-1", PlotFilter.NONE, PageQuery.of(10000, 100));
    }

    @Test
    void listMyPlots_pagingOutOfRange_is400() throws Exception {
        String[][] bad = {{"page", "-1"}, {"page", "10001"}, {"size", "0"}, {"size", "101"}, {"page", "abc"}};
        for (String[] param : bad) {
            mockMvc.perform(asSeller(get("/api/v1/plots")).param(param[0], param[1]))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.status").value(400));
        }
        verifyNoInteractions(listMyPlotsUseCase);
    }

    // ---------- updatePlot (D111/D113) ----------

    private static final String PLOT_ID = "6c2f3d4e-5a6b-4c7d-9e8f-0a1b2c3d4e5f";

    private static PlotRegistryItem item() {
        return PlotRegistryItem.from(PlotRegistryEntry.register(new RegistryEntryId(PLOT_ID), "seller-1", "Ho A",
                PlotFixtures.point(), PlotSource.MANUAL_PIN, new BigDecimal("8.5"), Province.DAK_LAK,
                Instant.parse("2026-10-24T03:00:00Z")), null);
    }

    @Test
    void updatePlot_pin_is200PlotRegistryItem_ownerFromPrincipal_labelOptional() throws Exception {
        when(updatePlotUseCase.withPin(any(), any(), any(), any())).thenReturn(item());

        String body = mockMvc.perform(asSeller(patch("/api/v1/plots/" + PLOT_ID))
                        .contentType(MediaType.APPLICATION_JSON).content(PIN.replace("\"householdLabel\":\"Ho A\",", "")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.registryEntryId").value(PLOT_ID))
                .andReturn().getResponse().getContentAsString();

        FrozenSchemas.assertApiSchema(FrozenSchemas.SUPPLEMENTARY_API, "PlotRegistryItem", objectMapper.readTree(body));
        ArgumentCaptor<UpdatePlotPinRequest> request = ArgumentCaptor.forClass(UpdatePlotPinRequest.class);
        verify(updatePlotUseCase).withPin(eq("seller-1"), eq(PLOT_ID), eq("key-1"), request.capture());
        assertThat(request.getValue().householdLabel()).isNull();
        assertThat(request.getValue().areaHectares()).isEqualByComparingTo("1.5");
    }

    @Test
    void updatePlot_kml_passesTheFileAndProvince() throws Exception {
        when(updatePlotUseCase.withKml(any(), any(), any(), any(), any())).thenReturn(item());

        mockMvc.perform(asSeller(patch("/api/v1/plots/" + PLOT_ID)).param("declaredProvince", "GIA_LAI")
                        .contentType(PlotController.KML).content(KML_BODY))
                .andExpect(status().isOk());

        ArgumentCaptor<byte[]> body = ArgumentCaptor.forClass(byte[].class);
        verify(updatePlotUseCase).withKml(eq("seller-1"), eq(PLOT_ID), eq("key-1"), body.capture(), eq(Province.GIA_LAI));
        assertThat(new String(body.getValue(), StandardCharsets.UTF_8)).isEqualTo(KML_BODY);
    }

    @Test
    void updatePlot_kmlWithoutProvince_orWithoutIdempotencyKey_is400() throws Exception {
        mockMvc.perform(asSeller(patch("/api/v1/plots/" + PLOT_ID)).contentType(PlotController.KML).content(KML_BODY))
                .andExpect(status().isBadRequest());
        mockMvc.perform(patch("/api/v1/plots/" + PLOT_ID).header("X-Gateway-Secret", "gw-secret")
                        .header("X-User-Id", "seller-1").header("X-User-Role", "SELLER")
                        .contentType(MediaType.APPLICATION_JSON).content(PIN))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(updatePlotUseCase);
    }

    @Test
    void updatePlot_errors_mapToTheContractCodes() throws Exception {
        when(updatePlotUseCase.withPin(any(), any(), any(), any()))
                .thenThrow(new PlotNotFoundException(PLOT_ID))
                .thenThrow(new PlotUnderReviewException(PLOT_ID))
                .thenThrow(new IllegalArgumentException("the household label cannot be changed"));

        mockMvc.perform(asSeller(patch("/api/v1/plots/" + PLOT_ID)).contentType(MediaType.APPLICATION_JSON).content(PIN))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("PLOT_NOT_FOUND"));
        mockMvc.perform(asSeller(patch("/api/v1/plots/" + PLOT_ID)).contentType(MediaType.APPLICATION_JSON).content(PIN))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PLOT_UNDER_REVIEW"));
        mockMvc.perform(asSeller(patch("/api/v1/plots/" + PLOT_ID)).contentType(MediaType.APPLICATION_JSON).content(PIN))
                .andExpect(status().isBadRequest());
    }

    @Test
    void updatePlot_asBuyer_is403() throws Exception {
        mockMvc.perform(patch("/api/v1/plots/" + PLOT_ID).header("X-Gateway-Secret", "gw-secret")
                        .header("X-User-Id", "buyer-1").header("X-User-Role", "BUYER").header("Idempotency-Key", "k")
                        .contentType(MediaType.APPLICATION_JSON).content(PIN))
                .andExpect(status().isForbidden());
        verifyNoInteractions(updatePlotUseCase);
    }

    // ---------- deletePlot (D113) ----------

    @Test
    void deletePlot_is204_ownerFromPrincipal() throws Exception {
        mockMvc.perform(asSeller(delete("/api/v1/plots/" + PLOT_ID)))
                .andExpect(status().isNoContent());
        verify(deletePlotUseCase).execute("seller-1", PLOT_ID);
    }

    @Test
    void deletePlot_errors_mapToTheContractCodes() throws Exception {
        doThrow(new PlotNotFoundException(PLOT_ID)).doThrow(new PlotUnderReviewException(PLOT_ID))
                .when(deletePlotUseCase).execute(any(), any());

        mockMvc.perform(asSeller(delete("/api/v1/plots/" + PLOT_ID)))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("PLOT_NOT_FOUND"));
        mockMvc.perform(asSeller(delete("/api/v1/plots/" + PLOT_ID)))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PLOT_UNDER_REVIEW"));
    }

    @Test
    void deletePlot_asBuyer_is403() throws Exception {
        mockMvc.perform(delete("/api/v1/plots/" + PLOT_ID).header("X-Gateway-Secret", "gw-secret")
                        .header("X-User-Id", "buyer-1").header("X-User-Role", "BUYER"))
                .andExpect(status().isForbidden());
        verifyNoInteractions(deletePlotUseCase);
    }

    @Test
    void listMyPlots_asBuyer_is403() throws Exception {
        mockMvc.perform(get("/api/v1/plots").header("X-Gateway-Secret", "gw-secret")
                        .header("X-User-Id", "buyer-1").header("X-User-Role", "BUYER"))
                .andExpect(status().isForbidden());
        verifyNoInteractions(listMyPlotsUseCase);
    }

    // ---------- #901 plot reads ----------

    @Test
    void getMyPlot_matchesTheFrozenSchema_ownerFromPrincipal() throws Exception {
        PlotRegistryItem item = PlotRegistryItem.from(PlotRegistryEntry.register(new RegistryEntryId(
                        "11111111-1111-4111-8111-111111111111"), "seller-1", "Ho A", PlotFixtures.point(),
                PlotSource.MANUAL_PIN, new BigDecimal("1.5"), Province.DAK_LAK, Instant.parse("2026-10-24T03:00:00Z")),
                null);
        when(getMyPlotUseCase.execute("seller-1", "plot-1")).thenReturn(new MyPlotDetail(
                new MyPlotDetail.GeoCheck(null, Instant.parse("2026-10-24T09:00:00Z"),
                        "Chưa kiểm tra được do lỗi tạm thời. Hệ thống sẽ thử lại."),
                MyPlotDetail.NextAction.NONE, item,
                Map.of("type", "Point", "coordinates", List.of(108.05, 12.66)),
                List.of(new MyPlotDetail.PlotListing("22222222-2222-4222-8222-222222222222", "Ca phe",
                        ListingStatus.AVAILABLE))));

        String body = mockMvc.perform(asSeller(get("/api/v1/plots/plot-1")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.item.householdLabel").value("Ho A"))
                .andExpect(jsonPath("$.geoJson.type").value("Point"))
                .andExpect(jsonPath("$.listings[0].status").value("AVAILABLE"))
                .andExpect(jsonPath("$.geoCheck.level").doesNotExist())
                .andExpect(jsonPath("$.geoCheck.checkedAt").value("2026-10-24T09:00:00Z"))
                .andExpect(jsonPath("$.nextAction").value("NONE"))
                .andReturn().getResponse().getContentAsString();
        FrozenSchemas.assertApiSchema(FrozenSchemas.SUPPLEMENTARY_API, "MyPlotDetail", objectMapper.readTree(body));
        // level null is sent, not left out (the schema requires it)
        assertThat(objectMapper.readTree(body).path("geoCheck").has("level")).isTrue();

        when(getMyPlotUseCase.execute("seller-1", "plot-2")).thenThrow(new NotPlotOwnerException("plot-2"));
        mockMvc.perform(asSeller(get("/api/v1/plots/plot-2"))).andExpect(status().isForbidden());
    }

    @Test
    void listMyPlotFiles_matchesTheFrozenSchema() throws Exception {
        when(listMyPlotFilesUseCase.execute("seller-1", "plot-1")).thenReturn(List.of(new PlotFileRow(
                "33333333-3333-4333-8333-333333333333", PlotFileKind.FIELD_PHOTO, "image/jpeg", "READY",
                Instant.parse("2026-12-19T03:00:00Z"))));

        String body = mockMvc.perform(asSeller(get("/api/v1/plots/plot-1/files")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].kind").value("FIELD_PHOTO"))
                .andExpect(jsonPath("$[0].status").value("READY"))
                .andReturn().getResponse().getContentAsString();
        for (JsonNode row : objectMapper.readTree(body)) {
            FrozenSchemas.assertApiSchema(FrozenSchemas.SUPPLEMENTARY_API, "PlotFileRow", row);
        }
    }

    @Test
    void downloadMyPlotFile_streamsWithPrivateHeaders() throws Exception {
        byte[] jpeg = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF};
        when(downloadMyPlotFileUseCase.execute("seller-1", "plot-1", "file-1")).thenReturn(new PlotFileContent(
                "field-photo-file-1.jpg", "image/jpeg", jpeg.length, new ByteArrayInputStream(jpeg)));

        mockMvc.perform(asSeller(get("/api/v1/plots/plot-1/files/file-1")))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", "image/jpeg"))
                .andExpect(header().string("Content-Length", "3"))
                .andExpect(header().string("Content-Disposition", "attachment; filename=\"field-photo-file-1.jpg\""))
                .andExpect(header().string("Cache-Control", "private, no-store"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(content().bytes(jpeg));

        when(downloadMyPlotFileUseCase.execute("seller-1", "plot-1", "file-2"))
                .thenThrow(PlotFileNotReadyException.rejected());
        mockMvc.perform(asSeller(get("/api/v1/plots/plot-1/files/file-2")))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("FILE_REJECTED"));
    }

    @Test
    void previewPlotImport_readsTheKml_andMatchesTheFrozenSchema() throws Exception {
        when(previewPlotImportUseCase.execute(eq("seller-1"), any(), eq(Province.DAK_LAK))).thenReturn(
                new PlotImportPreview(List.of(
                        new PlotImportPreview.PlacemarkPreview("Ho Moi", true, null,
                                Map.of("type", "Point", "coordinates", List.of(108.05, 12.66)), new BigDecimal("1.5")),
                        new PlotImportPreview.PlacemarkPreview("Ho A", false, "PLOT_LABEL_EXISTS", null, null))));

        String body = mockMvc.perform(asSeller(post("/api/v1/plots/import-preview"))
                        .param("declaredProvince", "DAK_LAK").contentType(PlotController.KML).content(KML_BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.plots[1].reason").value("PLOT_LABEL_EXISTS"))
                .andExpect(jsonPath("$.plots[1].geoJson").value(nullValue()))
                .andReturn().getResponse().getContentAsString();
        FrozenSchemas.assertApiSchema(FrozenSchemas.SUPPLEMENTARY_API, "PlotImportPreview",
                objectMapper.readTree(body));
        verify(importPlotsFromKmlUseCase, never()).execute(any(), any(), any(), any());

        mockMvc.perform(asSeller(post("/api/v1/plots/import-preview")).contentType(PlotController.KML)
                .content(KML_BODY)).andExpect(status().isBadRequest());
    }

    @Test
    void listMyPlots_passesItsFilters() throws Exception {
        when(listMyPlotsUseCase.execute(any(), any(), any())).thenReturn(new PlotRegistryPage(List.of(), 0, 20, 0, 0));

        mockMvc.perform(asSeller(get("/api/v1/plots")).param("q", "Ho A")
                        .param("geoVerificationStatus", "CHECKED").param("geoRiskLevel", "HIGH_RISK"))
                .andExpect(status().isOk());
        verify(listMyPlotsUseCase).execute("seller-1",
                new PlotFilter("Ho A", GeoVerificationStatus.CHECKED, GeoRiskLevel.HIGH_RISK), PageQuery.of(0, 20));

        mockMvc.perform(asSeller(get("/api/v1/plots")).param("geoRiskLevel", "LOW")).andExpect(status().isBadRequest());
        mockMvc.perform(asSeller(get("/api/v1/plots")).param("q", "x".repeat(101))).andExpect(status().isBadRequest());
    }

    // #901 Q7: reviewStatus takes the PlotReviewStatus values; anything else is 400
    @Test
    void listMyPlots_passesReviewStatus() throws Exception {
        when(listMyPlotsUseCase.execute(any(), any(), any())).thenReturn(new PlotRegistryPage(List.of(), 0, 20, 0, 0));

        mockMvc.perform(asSeller(get("/api/v1/plots")).param("reviewStatus", "NEEDS_EVIDENCE"))
                .andExpect(status().isOk());
        verify(listMyPlotsUseCase).execute("seller-1",
                new PlotFilter(null, null, null, PlotReviewStatus.NEEDS_EVIDENCE), PageQuery.of(0, 20));

        mockMvc.perform(asSeller(get("/api/v1/plots")).param("reviewStatus", "CLOSED"))
                .andExpect(status().isBadRequest());
    }
}

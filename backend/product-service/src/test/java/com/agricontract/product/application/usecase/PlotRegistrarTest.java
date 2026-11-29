package com.agricontract.product.application.usecase;

import com.agricontract.product.application.dto.RegisteredPlot;
import com.agricontract.product.common.exception.DuplicatePlotHouseholdException;
import com.agricontract.product.domain.model.PlotRegistryEntry;
import com.agricontract.product.domain.model.vo.GeoVerificationStatus;
import com.agricontract.product.domain.model.vo.PlotReviewFindings;
import com.agricontract.product.domain.model.vo.PlotReviewReason;
import com.agricontract.product.domain.model.vo.PlotSource;
import com.agricontract.product.domain.model.vo.Province;
import com.agricontract.product.domain.model.vo.ProvinceAssessment;
import com.agricontract.product.domain.model.vo.ProvinceCheck;
import com.agricontract.product.domain.model.vo.RegistryEntryId;
import com.agricontract.product.domain.model.vo.VerificationLevel;
import com.agricontract.product.domain.repository.PlotRegistryRepository;
import com.agricontract.product.domain.repository.ProvinceBoundaryRepository;
import com.agricontract.product.domain.service.PlotOverlapDetector;
import com.agricontract.product.domain.service.PlotGeometries;
import com.agricontract.product.testsupport.PlotFixtures;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

import java.text.Normalizer;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.math.BigDecimal;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PlotRegistrarTest {

    private static final Instant NOW = Instant.parse("2026-10-24T03:00:00Z");

    @Mock private PlotRegistryRepository plotRegistryRepository;
    @Mock private ProvinceBoundaryRepository provinceBoundaryRepository;
    @Mock private PlotReviewRaiser reviewRaiser;

    private PlotRegistrar registrar;

    @BeforeEach
    void setUp() {
        registrar = new PlotRegistrar(plotRegistryRepository, provinceBoundaryRepository,
                new PlotOverlapDetector(10, 10), reviewRaiser, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private static PlotRegistryEntry existing() {
        return PlotRegistryEntry.reconstruct(new RegistryEntryId("plot-1"), "seller-1", "Hộ Lê Văn A",
                PlotFixtures.point(), PlotSource.KML_IMPORT, null, VerificationLevel.SELF_DECLARED, Province.DAK_LAK,
                false, GeoVerificationStatus.UNVERIFIED, null, Instant.parse("2026-10-01T00:00:00Z"));
    }

    @Test
    void newHousehold_isCreatedPending() {
        when(plotRegistryRepository.findBySellerIdAndHouseholdLabel("seller-1", "Ho A")).thenReturn(Optional.empty());
        when(plotRegistryRepository.create(any())).thenAnswer(inv -> inv.getArgument(0));

        RegisteredPlot result = registrar.register("seller-1", " Ho A ", PlotFixtures.point(), PlotSource.MANUAL_PIN,
                null, Province.DAK_LAK);

        assertThat(result.created()).isTrue();
        assertThat(result.plot().householdLabel()).isEqualTo("Ho A");
        assertThat(result.plot().geoVerificationStatus()).isEqualTo(GeoVerificationStatus.PENDING);
        assertThat(result.plot().importedAt()).isEqualTo(NOW);
        verify(plotRegistryRepository, never()).update(any());
    }

    @Test
    void sameHousehold_inAnotherUnicodeForm_updatesTheExistingEntry() {
        String nfd = Normalizer.normalize("Hộ Lê Văn A", Normalizer.Form.NFD);
        when(plotRegistryRepository.findBySellerIdAndHouseholdLabel("seller-1", "Hộ Lê Văn A"))
                .thenReturn(Optional.of(existing()));
        when(plotRegistryRepository.update(any())).thenAnswer(inv -> inv.getArgument(0));

        RegisteredPlot result = registrar.register("seller-1", nfd, PlotFixtures.point(), PlotSource.KML_IMPORT,
                null, Province.LAM_DONG);

        assertThat(result.created()).isFalse();
        assertThat(result.plot().registryEntryId()).isEqualTo("plot-1");
        assertThat(result.plot().declaredProvince()).isEqualTo(Province.LAM_DONG);
        // same geometry: the finished check is kept
        assertThat(result.plot().geoVerificationStatus()).isEqualTo(GeoVerificationStatus.UNVERIFIED);
        verify(plotRegistryRepository, never()).create(any());
    }

    @Test
    void concurrentInsertOfTheSameHousehold_isAppliedOnTopOfTheWinner() {
        when(plotRegistryRepository.findBySellerIdAndHouseholdLabel("seller-1", "Hộ Lê Văn A"))
                .thenReturn(Optional.empty())
                .thenReturn(Optional.of(existing()));
        when(plotRegistryRepository.create(any()))
                .thenThrow(new DuplicatePlotHouseholdException("Hộ Lê Văn A", new DataIntegrityViolationException("uk")));
        when(plotRegistryRepository.update(any())).thenAnswer(inv -> inv.getArgument(0));

        RegisteredPlot result = registrar.register("seller-1", "Hộ Lê Văn A", PlotFixtures.point(),
                PlotSource.KML_IMPORT, null, Province.DAK_LAK);

        assertThat(result.created()).isFalse();
        ArgumentCaptor<PlotRegistryEntry> updated = ArgumentCaptor.forClass(PlotRegistryEntry.class);
        verify(plotRegistryRepository).update(updated.capture());
        assertThat(updated.getValue().getRegistryEntryId().value()).isEqualTo("plot-1");
        assertThat(updated.getValue().getImportedAt()).isEqualTo(NOW);
    }

    @Test
    void otherIntegrityError_isNotTakenForARace() {
        when(plotRegistryRepository.findBySellerIdAndHouseholdLabel("seller-1", "Ho A")).thenReturn(Optional.empty());
        DataIntegrityViolationException dataTooLong = new DataIntegrityViolationException("Data too long");
        when(plotRegistryRepository.create(any())).thenThrow(dataTooLong);

        assertThatThrownBy(() -> registrar.register("seller-1", "Ho A", PlotFixtures.point(), PlotSource.KML_IMPORT,
                null, Province.DAK_LAK)).isSameAs(dataTooLong);
        verify(plotRegistryRepository, times(1)).findBySellerIdAndHouseholdLabel(any(), any());
        verify(plotRegistryRepository, never()).update(any());
    }

    @Test
    void labelOver255Characters_isRejectedBeforeTheDatabase() {
        assertThatThrownBy(() -> registrar.register("seller-1", "a".repeat(256), PlotFixtures.point(),
                PlotSource.KML_IMPORT, null, Province.DAK_LAK)).isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(plotRegistryRepository);
    }

    private static ProvinceAssessment boundaries(Province first, Province... rest) {
        return new ProvinceAssessment("free-gis-data-34-2025-07", EnumSet.of(first, rest));
    }

    private void newHousehold() {
        when(plotRegistryRepository.findBySellerIdAndHouseholdLabel("seller-1", "Ho A")).thenReturn(Optional.empty());
        when(plotRegistryRepository.create(any())).thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    void coordinatesInAnotherProvince_areFlaggedAndAudited_withoutBlockingTheRegistration() {
        newHousehold();
        when(provinceBoundaryRepository.assess(any())).thenReturn(Optional.of(boundaries(Province.LAM_DONG)));
        when(plotRegistryRepository.recordProvinceCheck(any())).thenReturn(true);

        RegisteredPlot result = registrar.register("seller-1", "Ho A", PlotFixtures.point(), PlotSource.MANUAL_PIN,
                null, Province.DAK_LAK);

        assertThat(result.created()).isTrue();
        ArgumentCaptor<ProvinceCheck> check = ArgumentCaptor.forClass(ProvinceCheck.class);
        verify(plotRegistryRepository).recordProvinceCheck(check.capture());
        assertThat(check.getValue().mismatch()).isTrue();
        assertThat(check.getValue().declaredProvince()).isEqualTo(Province.DAK_LAK);
        assertThat(check.getValue().matchedProvinces()).containsExactly(Province.LAM_DONG);
        assertThat(check.getValue().geometryHash()).isEqualTo(PlotFixtures.point().geometryHash());
        assertThat(check.getValue().checkedAt()).isEqualTo(NOW);
        // checked after the row exists, so the audit record has its foreign key
        var order = inOrder(plotRegistryRepository);
        order.verify(plotRegistryRepository).create(any());
        order.verify(plotRegistryRepository).recordProvinceCheck(any());
    }

    @Test
    void plotOnAProvincialBorder_touchingTheDeclaredProvince_isNotFlagged() {
        newHousehold();
        when(provinceBoundaryRepository.assess(any()))
                .thenReturn(Optional.of(boundaries(Province.LAM_DONG, Province.DAK_LAK)));
        when(plotRegistryRepository.recordProvinceCheck(any())).thenReturn(true);

        registrar.register("seller-1", "Ho A", PlotFixtures.point(), PlotSource.MANUAL_PIN, null, Province.DAK_LAK);

        ArgumentCaptor<ProvinceCheck> check = ArgumentCaptor.forClass(ProvinceCheck.class);
        verify(plotRegistryRepository).recordProvinceCheck(check.capture());
        assertThat(check.getValue().mismatch()).isFalse();
        assertThat(check.getValue().matchedProvinces()).containsExactly(Province.LAM_DONG, Province.DAK_LAK);
    }

    @Test
    void noBoundaryData_recordsNoCheck_andNeverReadsAsAMismatch() {
        newHousehold();
        when(provinceBoundaryRepository.assess(any())).thenReturn(Optional.empty());

        RegisteredPlot result = registrar.register("seller-1", "Ho A", PlotFixtures.point(), PlotSource.MANUAL_PIN,
                null, Province.DAK_LAK);

        assertThat(result.created()).isTrue();
        verify(plotRegistryRepository, never()).recordProvinceCheck(any());
    }

    @Test
    void failingCheck_doesNotFailTheRegistration() {
        newHousehold();
        when(provinceBoundaryRepository.assess(any())).thenThrow(new IllegalStateException("bad boundary load"));

        RegisteredPlot result = registrar.register("seller-1", "Ho A", PlotFixtures.point(), PlotSource.MANUAL_PIN,
                null, Province.DAK_LAK);

        assertThat(result.created()).isTrue();
        verify(plotRegistryRepository, never()).recordProvinceCheck(any());
    }

    @Test
    void reimport_isCheckedAgainForTheNewDeclaredProvince() {
        PlotRegistryEntry flagged = PlotRegistryEntry.reconstruct(new RegistryEntryId("plot-1"), "seller-1",
                "Hộ Lê Văn A", PlotFixtures.point(), PlotSource.KML_IMPORT, null, VerificationLevel.SELF_DECLARED,
                Province.LAM_DONG, true, GeoVerificationStatus.UNVERIFIED, null, Instant.parse("2026-10-01T00:00:00Z"));
        when(plotRegistryRepository.findBySellerIdAndHouseholdLabel("seller-1", "Hộ Lê Văn A"))
                .thenReturn(Optional.of(flagged));
        when(plotRegistryRepository.update(any())).thenAnswer(inv -> inv.getArgument(0));
        when(provinceBoundaryRepository.assess(any())).thenReturn(Optional.of(boundaries(Province.DAK_LAK)));
        when(plotRegistryRepository.recordProvinceCheck(any())).thenReturn(true);

        registrar.register("seller-1", "Hộ Lê Văn A", PlotFixtures.point(), PlotSource.KML_IMPORT, null,
                Province.DAK_LAK);

        ArgumentCaptor<ProvinceCheck> check = ArgumentCaptor.forClass(ProvinceCheck.class);
        verify(plotRegistryRepository).recordProvinceCheck(check.capture());
        assertThat(check.getValue().registryEntryId().value()).isEqualTo("plot-1");
        assertThat(check.getValue().mismatch()).isFalse();
        assertThat(flagged.isProvinceMismatch()).isFalse();
    }

    private static PlotRegistryEntry othersPin(String id, double lng, double lat) {
        return PlotRegistryEntry.register(new RegistryEntryId(id), "seller-2", "Ho " + id,
                PlotGeometries.point(lng, lat, new BigDecimal("1.5")), PlotSource.MANUAL_PIN, null, Province.DAK_LAK,
                NOW);
    }

    @Test
    void newPlotOnAnotherSellersPin_opensAnOverlapReview_withoutBlockingTheRegistration() {
        newHousehold();
        // the fixture pin, 0.000010 deg of latitude away: about 1 m
        when(plotRegistryRepository.findOtherSellersNear(eq("seller-1"), any(), eq(10d)))
                .thenReturn(List.of(othersPin("plot-9", 108.050123, 12.666799)));

        RegisteredPlot result = registrar.register("seller-1", "Ho A", PlotFixtures.point(), PlotSource.MANUAL_PIN,
                null, Province.DAK_LAK);

        assertThat(result.created()).isTrue();
        ArgumentCaptor<PlotReviewFindings> findings = ArgumentCaptor.forClass(PlotReviewFindings.class);
        verify(reviewRaiser).raise(eq(new RegistryEntryId(result.plot().registryEntryId())), findings.capture());
        assertThat(findings.getValue().reasons()).containsExactly(PlotReviewReason.OVERLAP);
        assertThat(findings.getValue().overlaps()).singleElement()
                .satisfies(o -> assertThat(o.otherRegistryEntryId().value()).isEqualTo("plot-9"));
    }

    @Test
    void replayOfTheSameShape_isNotComparedAgain() {
        when(plotRegistryRepository.findBySellerIdAndHouseholdLabel("seller-1", "Hộ Lê Văn A"))
                .thenReturn(Optional.of(existing()));
        when(plotRegistryRepository.update(any())).thenAnswer(inv -> inv.getArgument(0));

        registrar.register("seller-1", "Hộ Lê Văn A", PlotFixtures.point(), PlotSource.KML_IMPORT, null,
                Province.DAK_LAK);

        verify(plotRegistryRepository, never()).findOtherSellersNear(any(), any(), anyDouble());
        verifyNoInteractions(reviewRaiser);
    }

    @Test
    void reimportWithANewShape_isComparedAgain() {
        when(plotRegistryRepository.findBySellerIdAndHouseholdLabel("seller-1", "Hộ Lê Văn A"))
                .thenReturn(Optional.of(existing()));
        when(plotRegistryRepository.update(any())).thenAnswer(inv -> inv.getArgument(0));

        registrar.register("seller-1", "Hộ Lê Văn A", PlotGeometries.point(108.06, 12.67, new BigDecimal("1.5")),
                PlotSource.KML_IMPORT, null, Province.DAK_LAK);

        verify(plotRegistryRepository).findOtherSellersNear(eq("seller-1"), any(), eq(10d));
        // the open review follows the new shape rather than keeping the old shape's overlaps
        verify(reviewRaiser).plotReshaped(eq(new RegistryEntryId("plot-1")), any());
        verify(reviewRaiser, never()).raise(any(), any());
    }

    @Test
    void failingOverlapCheck_doesNotFailTheRegistration() {
        newHousehold();
        when(plotRegistryRepository.findOtherSellersNear(any(), any(), anyDouble()))
                .thenThrow(new IllegalStateException("spatial query failed"));

        assertThat(registrar.register("seller-1", "Ho A", PlotFixtures.point(), PlotSource.MANUAL_PIN, null,
                Province.DAK_LAK).created()).isTrue();
        verifyNoInteractions(reviewRaiser);
    }
}

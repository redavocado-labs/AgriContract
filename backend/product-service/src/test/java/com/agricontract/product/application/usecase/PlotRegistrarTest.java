package com.agricontract.product.application.usecase;

import java.util.EnumSet;
import org.mockito.InOrder;
import com.agricontract.product.testsupport.InlineTransactionRunner;
import com.agricontract.product.domain.repository.ProvinceBoundaryRepository;
import com.agricontract.product.domain.model.vo.ProvinceCheck;
import com.agricontract.product.domain.model.vo.ProvinceAssessment;
import com.agricontract.product.common.exception.DuplicatePlotHouseholdException;
import com.agricontract.product.common.exception.PlotLabelExistsException;
import com.agricontract.product.domain.model.PlotRegistryEntry;
import com.agricontract.product.domain.model.vo.GeoVerificationStatus;
import com.agricontract.product.domain.model.vo.PlotReviewFindings;
import com.agricontract.product.domain.model.vo.PlotReviewReason;
import com.agricontract.product.domain.model.vo.PlotSource;
import com.agricontract.product.domain.model.vo.Province;
import com.agricontract.product.domain.model.vo.RegistryEntryId;
import com.agricontract.product.domain.model.vo.VerificationLevel;
import com.agricontract.product.domain.repository.PlotRegistryRepository;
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
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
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
                new PlotOverlapDetector(10), reviewRaiser, new InlineTransactionRunner(),
                Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private static PlotRegistryEntry existing() {
        return PlotRegistryEntry.reconstruct(new RegistryEntryId("plot-1"), "seller-1", "Hộ Lê Văn A",
                PlotFixtures.point(), PlotSource.KML_IMPORT, null, VerificationLevel.SELF_DECLARED, Province.DAK_LAK, false,
                GeoVerificationStatus.UNVERIFIED, null, Instant.parse("2026-10-01T00:00:00Z"), null);
    }

    @Test
    void newHousehold_isCreatedPending() {
        when(plotRegistryRepository.findBySellerIdAndHouseholdLabel("seller-1", "Ho A")).thenReturn(Optional.empty());
        when(plotRegistryRepository.create(any())).thenAnswer(inv -> inv.getArgument(0));

        PlotRegistryEntry plot = registrar.create("seller-1", " Ho A ", PlotFixtures.point(), PlotSource.MANUAL_PIN,
                null, Province.DAK_LAK);

        assertThat(plot.getHouseholdLabel()).isEqualTo("Ho A");
        assertThat(plot.getGeoVerificationStatus()).isEqualTo(GeoVerificationStatus.PENDING);
        assertThat(plot.getImportedAt()).isEqualTo(NOW);
        verify(plotRegistryRepository, never()).update(any());
        // compared with other sellers' plots only after the commit (checkOverlaps)
        verifyNoInteractions(reviewRaiser);
    }

    @Test
    void householdTheSellerAlreadyHas_inAnotherUnicodeForm_isRefusedAndNothingChanges() {
        String nfd = Normalizer.normalize("Hộ Lê Văn A", Normalizer.Form.NFD);
        when(plotRegistryRepository.findBySellerIdAndHouseholdLabel("seller-1", "Hộ Lê Văn A"))
                .thenReturn(Optional.of(existing()));

        assertThatThrownBy(() -> registrar.create("seller-1", nfd, PlotFixtures.point(), PlotSource.KML_IMPORT,
                null, Province.LAM_DONG))
                .isInstanceOf(PlotLabelExistsException.class)
                .hasFieldOrPropertyWithValue("code", "PLOT_LABEL_EXISTS");
        verify(plotRegistryRepository, never()).create(any());
        verify(plotRegistryRepository, never()).update(any());
        verifyNoInteractions(reviewRaiser);
    }

    @Test
    void concurrentInsertOfTheSameHousehold_reachesTheCaller_whoseTransactionRollsBack() {
        when(plotRegistryRepository.findBySellerIdAndHouseholdLabel("seller-1", "Hộ Lê Văn A"))
                .thenReturn(Optional.empty());
        when(plotRegistryRepository.create(any()))
                .thenThrow(new DuplicatePlotHouseholdException("Hộ Lê Văn A", new DataIntegrityViolationException("uk")));

        assertThatThrownBy(() -> registrar.create("seller-1", "Hộ Lê Văn A", PlotFixtures.point(),
                PlotSource.KML_IMPORT, null, Province.DAK_LAK)).isInstanceOf(DuplicatePlotHouseholdException.class);
        verify(plotRegistryRepository, never()).update(any());
        verifyNoInteractions(reviewRaiser);
    }

    @Test
    void otherIntegrityError_isNotTakenForARace() {
        when(plotRegistryRepository.findBySellerIdAndHouseholdLabel("seller-1", "Ho A")).thenReturn(Optional.empty());
        DataIntegrityViolationException dataTooLong = new DataIntegrityViolationException("Data too long");
        when(plotRegistryRepository.create(any())).thenThrow(dataTooLong);

        assertThatThrownBy(() -> registrar.create("seller-1", "Ho A", PlotFixtures.point(), PlotSource.KML_IMPORT,
                null, Province.DAK_LAK)).isSameAs(dataTooLong);
        verify(plotRegistryRepository, times(1)).findBySellerIdAndHouseholdLabel(any(), any());
        verify(plotRegistryRepository, never()).update(any());
    }

    @Test
    void labelOver255Characters_isRejectedBeforeTheDatabase() {
        assertThatThrownBy(() -> registrar.create("seller-1", "a".repeat(256), PlotFixtures.point(),
                PlotSource.KML_IMPORT, null, Province.DAK_LAK)).isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(plotRegistryRepository);
    }



    private static PlotRegistryEntry othersPin(String id, double lng, double lat) {
        return PlotRegistryEntry.register(new RegistryEntryId(id), "seller-2", "Ho " + id,
                PlotGeometries.point(lng, lat, new BigDecimal("1.5")), PlotSource.MANUAL_PIN, null, Province.DAK_LAK,
                NOW);
    }

    @Test
    void plotOnAnotherSellersPin_opensAnOverlapReview() {
        // the fixture pin, 0.000010 deg of latitude away: about 1 m
        when(plotRegistryRepository.findOtherSellersNear(eq("seller-1"), any()))
                .thenReturn(List.of(othersPin("plot-9", 108.050123, 12.666799)));

        registrar.checkOverlaps(existing());

        ArgumentCaptor<PlotReviewFindings> findings = ArgumentCaptor.forClass(PlotReviewFindings.class);
        // with the shape that was checked, so a stale check changes nothing under the lock (D113)
        verify(reviewRaiser).raise(eq(new RegistryEntryId("plot-1")), eq(existing().shape()), findings.capture());
        assertThat(findings.getValue().reasons()).containsExactly(PlotReviewReason.OVERLAP);
        assertThat(findings.getValue().overlaps()).singleElement()
                .satisfies(o -> assertThat(o.otherRegistryEntryId().value()).isEqualTo("plot-9"));
    }

    @Test
    void failingOverlapCheck_doesNotFailTheWrite() {
        when(plotRegistryRepository.findOtherSellersNear(any(), any()))
                .thenThrow(new IllegalStateException("spatial query failed"));

        assertThatCode(() -> registrar.checkOverlaps(existing())).doesNotThrowAnyException();
        verifyNoInteractions(reviewRaiser);
    }

    // ---------- province cross-check (design §2.2.2, D107) ----------

    private static ProvinceAssessment boundaries(Province first, Province... rest) {
        return new ProvinceAssessment("free-gis-data-34-2025-07", EnumSet.of(first, rest));
    }

    @Test
    void coordinatesInAnotherProvince_areFlaggedAudited_andReviewedTogether() {
        PlotRegistryEntry plot = existing();
        when(provinceBoundaryRepository.assess(any())).thenReturn(Optional.of(boundaries(Province.LAM_DONG)));
        when(plotRegistryRepository.recordProvinceCheck(any())).thenReturn(true);

        registrar.checkProvince(plot);

        ArgumentCaptor<ProvinceCheck> check = ArgumentCaptor.forClass(ProvinceCheck.class);
        InOrder order = inOrder(plotRegistryRepository, reviewRaiser);
        order.verify(plotRegistryRepository).recordProvinceCheck(check.capture());
        // D107: the mismatch opens (or extends) the plot's UC12 review, on the shape that was compared
        order.verify(reviewRaiser).raise(new RegistryEntryId("plot-1"), plot.shape(),
                PlotReviewFindings.provinceMismatch());
        assertThat(check.getValue().mismatch()).isTrue();
        assertThat(check.getValue().declaredProvince()).isEqualTo(Province.DAK_LAK);
        assertThat(check.getValue().matchedProvinces()).containsExactly(Province.LAM_DONG);
        assertThat(check.getValue().shape()).isEqualTo(plot.shape());
        assertThat(check.getValue().checkedAt()).isEqualTo(NOW);
    }

    @Test
    void plotOnAProvincialBorder_touchingTheDeclaredProvince_isNotFlagged() {
        when(provinceBoundaryRepository.assess(any()))
                .thenReturn(Optional.of(boundaries(Province.LAM_DONG, Province.DAK_LAK)));
        when(plotRegistryRepository.recordProvinceCheck(any())).thenReturn(true);

        registrar.checkProvince(existing());

        ArgumentCaptor<ProvinceCheck> check = ArgumentCaptor.forClass(ProvinceCheck.class);
        verify(plotRegistryRepository).recordProvinceCheck(check.capture());
        assertThat(check.getValue().mismatch()).isFalse();
        assertThat(check.getValue().matchedProvinces()).containsExactly(Province.LAM_DONG, Province.DAK_LAK);
        verifyNoInteractions(reviewRaiser);
    }

    @Test
    void noBoundaryData_recordsNoCheck_andNeverReadsAsAMismatch() {
        when(provinceBoundaryRepository.assess(any())).thenReturn(Optional.empty());

        registrar.checkProvince(existing());

        verify(plotRegistryRepository, never()).recordProvinceCheck(any());
        verifyNoInteractions(reviewRaiser);
    }

    // the plot changed (or was deleted) since the check read it: the result and its review are both dropped
    @Test
    void resultOvertakenByAnEdit_raisesNoReview() {
        when(provinceBoundaryRepository.assess(any())).thenReturn(Optional.of(boundaries(Province.LAM_DONG)));
        when(plotRegistryRepository.recordProvinceCheck(any())).thenReturn(false);

        registrar.checkProvince(existing());

        verifyNoInteractions(reviewRaiser);
    }

    @Test
    void failingCheckOrReview_doesNotFailTheWrite() {
        when(provinceBoundaryRepository.assess(any())).thenReturn(Optional.of(boundaries(Province.LAM_DONG)));
        when(plotRegistryRepository.recordProvinceCheck(any())).thenReturn(true);
        doThrow(new IllegalStateException("review store down")).when(reviewRaiser).raise(any(), any(), any());

        assertThatCode(() -> registrar.checkProvince(existing())).doesNotThrowAnyException();

        when(provinceBoundaryRepository.assess(any())).thenThrow(new IllegalStateException("bad boundary load"));
        assertThatCode(() -> registrar.checkProvince(existing())).doesNotThrowAnyException();
    }

    @Test
    void newShape_runsTheProvinceAndTheOverlapCheck() {
        when(provinceBoundaryRepository.assess(any())).thenReturn(Optional.empty());

        registrar.checkNewShape(existing());

        verify(provinceBoundaryRepository).assess(any());
        verify(plotRegistryRepository).findOtherSellersNear(eq("seller-1"), any());
    }
}

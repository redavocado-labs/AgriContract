package com.agricontract.product.application.usecase;

import com.agricontract.product.application.dto.PlotResponse;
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
    @Mock private PlotReviewRaiser reviewRaiser;

    private PlotRegistrar registrar;

    @BeforeEach
    void setUp() {
        registrar = new PlotRegistrar(plotRegistryRepository,
                new PlotOverlapDetector(10), reviewRaiser, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private static PlotRegistryEntry existing() {
        return PlotRegistryEntry.reconstruct(new RegistryEntryId("plot-1"), "seller-1", "Hộ Lê Văn A",
                PlotFixtures.point(), PlotSource.KML_IMPORT, null, VerificationLevel.SELF_DECLARED, Province.DAK_LAK,
                GeoVerificationStatus.UNVERIFIED, null, Instant.parse("2026-10-01T00:00:00Z"), null);
    }

    @Test
    void newHousehold_isCreatedPending() {
        when(plotRegistryRepository.findBySellerIdAndHouseholdLabel("seller-1", "Ho A")).thenReturn(Optional.empty());
        when(plotRegistryRepository.create(any())).thenAnswer(inv -> inv.getArgument(0));

        PlotResponse plot = registrar.register("seller-1", " Ho A ", PlotFixtures.point(), PlotSource.MANUAL_PIN,
                null, Province.DAK_LAK);

        assertThat(plot.householdLabel()).isEqualTo("Ho A");
        assertThat(plot.geoVerificationStatus()).isEqualTo(GeoVerificationStatus.PENDING);
        assertThat(plot.importedAt()).isEqualTo(NOW);
        verify(plotRegistryRepository, never()).update(any());
    }

    @Test
    void householdTheSellerAlreadyHas_inAnotherUnicodeForm_isRefusedAndNothingChanges() {
        String nfd = Normalizer.normalize("Hộ Lê Văn A", Normalizer.Form.NFD);
        when(plotRegistryRepository.findBySellerIdAndHouseholdLabel("seller-1", "Hộ Lê Văn A"))
                .thenReturn(Optional.of(existing()));

        assertThatThrownBy(() -> registrar.register("seller-1", nfd, PlotFixtures.point(), PlotSource.KML_IMPORT,
                null, Province.LAM_DONG))
                .isInstanceOf(PlotLabelExistsException.class)
                .hasFieldOrPropertyWithValue("code", "PLOT_LABEL_EXISTS");
        verify(plotRegistryRepository, never()).create(any());
        verify(plotRegistryRepository, never()).update(any());
        verifyNoInteractions(reviewRaiser);
    }

    @Test
    void concurrentInsertOfTheSameHousehold_isRefusedLikeAnExistingLabel() {
        when(plotRegistryRepository.findBySellerIdAndHouseholdLabel("seller-1", "Hộ Lê Văn A"))
                .thenReturn(Optional.empty());
        when(plotRegistryRepository.create(any()))
                .thenThrow(new DuplicatePlotHouseholdException("Hộ Lê Văn A", new DataIntegrityViolationException("uk")));

        assertThatThrownBy(() -> registrar.register("seller-1", "Hộ Lê Văn A", PlotFixtures.point(),
                PlotSource.KML_IMPORT, null, Province.DAK_LAK)).isInstanceOf(PlotLabelExistsException.class);
        verify(plotRegistryRepository, never()).update(any());
        verifyNoInteractions(reviewRaiser);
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


    private void newHousehold() {
        when(plotRegistryRepository.findBySellerIdAndHouseholdLabel("seller-1", "Ho A")).thenReturn(Optional.empty());
        when(plotRegistryRepository.create(any())).thenAnswer(inv -> inv.getArgument(0));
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
        when(plotRegistryRepository.findOtherSellersNear(eq("seller-1"), any()))
                .thenReturn(List.of(othersPin("plot-9", 108.050123, 12.666799)));

        PlotResponse plot = registrar.register("seller-1", "Ho A", PlotFixtures.point(), PlotSource.MANUAL_PIN,
                null, Province.DAK_LAK);

        ArgumentCaptor<PlotReviewFindings> findings = ArgumentCaptor.forClass(PlotReviewFindings.class);
        verify(reviewRaiser).raise(eq(new RegistryEntryId(plot.registryEntryId())), findings.capture());
        assertThat(findings.getValue().reasons()).containsExactly(PlotReviewReason.OVERLAP);
        assertThat(findings.getValue().overlaps()).singleElement()
                .satisfies(o -> assertThat(o.otherRegistryEntryId().value()).isEqualTo("plot-9"));
    }

    @Test
    void reshapedPlot_isComparedAgain() {
        PlotRegistryEntry plot = existing();

        registrar.reshaped(plot);

        verify(plotRegistryRepository).findOtherSellersNear(eq("seller-1"), any());
        verify(reviewRaiser).raise(eq(new RegistryEntryId("plot-1")), any());
    }

    @Test
    void failingOverlapCheck_doesNotFailTheRegistration() {
        newHousehold();
        when(plotRegistryRepository.findOtherSellersNear(any(), any()))
                .thenThrow(new IllegalStateException("spatial query failed"));

        assertThat(registrar.register("seller-1", "Ho A", PlotFixtures.point(), PlotSource.MANUAL_PIN, null,
                Province.DAK_LAK)).isNotNull();
        verifyNoInteractions(reviewRaiser);
    }
}

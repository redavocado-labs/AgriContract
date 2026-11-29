package com.agricontract.product.application.usecase;

import com.agricontract.product.application.dto.RegisteredPlot;
import com.agricontract.product.common.exception.DuplicatePlotHouseholdException;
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
                GeoVerificationStatus.UNVERIFIED, null, Instant.parse("2026-10-01T00:00:00Z"));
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

        verify(plotRegistryRepository, never()).findOtherSellersNear(any(), any());
        verifyNoInteractions(reviewRaiser);
    }

    @Test
    void reimportWithANewShape_isComparedAgain() {
        when(plotRegistryRepository.findBySellerIdAndHouseholdLabel("seller-1", "Hộ Lê Văn A"))
                .thenReturn(Optional.of(existing()));
        when(plotRegistryRepository.update(any())).thenAnswer(inv -> inv.getArgument(0));

        registrar.register("seller-1", "Hộ Lê Văn A", PlotGeometries.point(108.06, 12.67, new BigDecimal("1.5")),
                PlotSource.KML_IMPORT, null, Province.DAK_LAK);

        verify(plotRegistryRepository).findOtherSellersNear(eq("seller-1"), any());
        // the open review follows the new shape rather than keeping the old shape's overlaps
        verify(reviewRaiser).plotReshaped(eq(new RegistryEntryId("plot-1")), any());
        verify(reviewRaiser, never()).raise(any(), any());
    }

    @Test
    void failingOverlapCheck_doesNotFailTheRegistration() {
        newHousehold();
        when(plotRegistryRepository.findOtherSellersNear(any(), any()))
                .thenThrow(new IllegalStateException("spatial query failed"));

        assertThat(registrar.register("seller-1", "Ho A", PlotFixtures.point(), PlotSource.MANUAL_PIN, null,
                Province.DAK_LAK).created()).isTrue();
        verifyNoInteractions(reviewRaiser);
    }
}

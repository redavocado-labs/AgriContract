package com.agricontract.product.application.usecase;

import com.agricontract.product.common.exception.PlotNotOwnedException;
import com.agricontract.product.domain.model.PlotRegistryEntry;
import com.agricontract.product.domain.model.vo.GeoRiskLevel;
import com.agricontract.product.domain.model.vo.GeoVerificationStatus;
import com.agricontract.product.domain.model.vo.ListingPlot;
import com.agricontract.product.domain.model.vo.PlotSource;
import com.agricontract.product.domain.model.vo.Province;
import com.agricontract.product.domain.model.vo.RegistryEntryId;
import com.agricontract.product.domain.model.vo.VerificationLevel;
import com.agricontract.product.domain.repository.PlotRegistryRepository;
import com.agricontract.product.testsupport.PlotFixtures;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

// D113: a deleted plot cannot back a new listing, but a listing keeps the copy it already holds
@ExtendWith(MockitoExtension.class)
class ListingPlotPickerTest {

    private static final Instant T0 = Instant.parse("2026-10-24T00:00:00Z");

    @Mock private PlotRegistryRepository plotRegistryRepository;

    private ListingPlotPicker picker;

    @BeforeEach
    void setUp() {
        picker = new ListingPlotPicker(plotRegistryRepository);
    }

    private static PlotRegistryEntry plot(String id, Instant deletedAt) {
        return PlotRegistryEntry.reconstruct(new RegistryEntryId(id), "seller-1", "Ho " + id, PlotFixtures.point(),
                PlotSource.KML_IMPORT, null, VerificationLevel.SELF_DECLARED, Province.DAK_LAK, false,
                GeoVerificationStatus.CHECKED, GeoRiskLevel.LOW_RISK, T0, deletedAt);
    }

    @Test
    void newlyTickedDeletedPlot_isRefusedLikeAnUnknownId() {
        when(plotRegistryRepository.findAllById(any())).thenReturn(List.of(plot("plot-1", T0)));

        assertThatThrownBy(() -> picker.pick("seller-1", List.of("plot-1")))
                .isInstanceOf(PlotNotOwnedException.class)
                .hasFieldOrPropertyWithValue("code", "PLOT_NOT_OWNED");
        assertThatThrownBy(() -> picker.pick("seller-1", List.of("plot-1"), Set.of(new RegistryEntryId("plot-2"))))
                .isInstanceOf(PlotNotOwnedException.class);
    }

    @Test
    void deletedPlotTheListingAlreadyHolds_canBeKept() {
        when(plotRegistryRepository.findAllById(any())).thenReturn(List.of(plot("plot-1", T0), plot("plot-2", null)));

        List<ListingPlot> plots = picker.pick("seller-1", List.of("plot-1", "plot-2"),
                Set.of(new RegistryEntryId("plot-1")));

        assertThat(plots).extracting(p -> p.sourceRegistryEntryId().value()).containsExactly("plot-1", "plot-2");
    }
}

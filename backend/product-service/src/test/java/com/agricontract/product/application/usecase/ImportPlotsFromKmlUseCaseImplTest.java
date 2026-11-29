package com.agricontract.product.application.usecase;

import java.util.Optional;
import java.util.List;
import com.agricontract.product.testsupport.InlineTransactionRunner;
import com.agricontract.product.domain.model.vo.PlotWriteOperation;
import com.agricontract.product.common.exception.NoPlacemarkImportedException;
import com.agricontract.product.common.exception.IdempotencyKeyReusedException;
import com.agricontract.product.application.dto.PlotImportResult;
import com.agricontract.product.application.dto.PlotResponse;
import com.agricontract.product.common.exception.PlotLabelExistsException;
import com.agricontract.product.domain.model.PlotRegistryEntry;
import com.agricontract.product.domain.model.vo.GeometryType;
import com.agricontract.product.domain.model.vo.PlotGeometry;
import com.agricontract.product.domain.model.vo.PlotSource;
import com.agricontract.product.domain.model.vo.Province;
import com.agricontract.product.domain.model.vo.RegistryEntryId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ImportPlotsFromKmlUseCaseImplTest {

    private static final String SELLER = "seller-1";

    private static final String KEY = "key-1";

    @Mock private PlotRegistrar plotRegistrar;
    @Mock private PlotWriteKeys writeKeys;

    private ImportPlotsFromKmlUseCaseImpl useCase;

    @BeforeEach
    void setUp() {
        useCase = new ImportPlotsFromKmlUseCaseImpl(plotRegistrar, writeKeys, new InlineTransactionRunner());
    }

    private static byte[] kml(String placemarks) {
        return ("<kml xmlns=\"http://www.opengis.net/kml/2.2\"><Document>" + placemarks + "</Document></kml>")
                .getBytes(StandardCharsets.UTF_8);
    }

    private static String point(String name, String area) {
        String extended = area == null ? ""
                : "<ExtendedData><Data name=\"area_ha\"><value>" + area + "</value></Data></ExtendedData>";
        return "<Placemark><name>" + name + "</name>" + extended
                + "<Point><coordinates>108.05,12.66</coordinates></Point></Placemark>";
    }

    private static PlotRegistryEntry stored(String label, PlotGeometry geometry) {
        return PlotRegistryEntry.register(new RegistryEntryId("id-" + label), SELLER, label,
                geometry, PlotSource.KML_IMPORT, null, Province.DAK_LAK, Instant.parse("2026-10-24T00:00:00Z"));
    }

    @Test
    void goodPlacemarksAreStored_badOnesAreReportedByName_aHouseholdTheSellerHasIncluded() {
        when(plotRegistrar.create(eq(SELLER), anyString(), any(), eq(PlotSource.KML_IMPORT), isNull(),
                eq(Province.DAK_LAK)))
                .thenAnswer(inv -> {
                    if ("Ho B".equals(inv.getArgument(1))) {
                        throw new PlotLabelExistsException("Ho B");
                    }
                    return stored(inv.getArgument(1), inv.getArgument(2));
                });

        PlotImportResult result = useCase.execute(SELLER, KEY, kml(
                point("Ho A", "1.5")
                        + point("Ho B", "2")
                        + point("No area", null)
                        + point("Too big", "4.5")
                        + "<Placemark><name>Outside</name><ExtendedData><Data name=\"area_ha\"><value>1</value></Data>"
                        + "</ExtendedData><Point><coordinates>12.66,108.05</coordinates></Point></Placemark>"
                        + point("Ho A", "1.5")), Province.DAK_LAK);

        assertThat(result.created()).extracting(PlotResponse::householdLabel).containsExactly("Ho A");
        assertThat(result.rejected()).extracting(PlotImportResult.Rejection::placemark)
                .containsExactly("Ho B", "No area", "Too big", "Outside", "Ho A");
        assertThat(result.rejected().get(0).reason()).isEqualTo("PLOT_LABEL_EXISTS");
        assertThat(result.rejected().get(1).reason()).contains("area_ha");
        assertThat(result.rejected().get(2).reason()).contains("POLYGON");
        assertThat(result.rejected().get(4).reason()).contains("more than once");
        verify(plotRegistrar, times(2)).create(any(), any(), any(), any(), any(), any());
        // the plots and the key commit together, the province and overlap checks run after the commit (D113)
        verify(writeKeys).record(eq(SELLER), eq(KEY), any(), eq(201), eq(result));
        verify(plotRegistrar).checkNewShape(argThat(e -> e.getHouseholdLabel().equals("Ho A")));
    }

    @Test
    void labelTooLong_orAreaTooLarge_isRejectedPerPlacemark_andTheRestOfTheFileGoesIn() {
        when(plotRegistrar.create(any(), any(), any(), any(), any(), any()))
                .thenAnswer(inv -> stored(inv.getArgument(1), inv.getArgument(2)));
        String longName = "Ho " + "a".repeat(300);

        PlotImportResult result = useCase.execute(SELLER, KEY, kml(
                point("Ho A", "1")
                        + point(longName, "1")
                        + """
                        <Placemark><name>Huge</name><Polygon><outerBoundaryIs><LinearRing><coordinates>
                        107.0,12.0 108.0,12.0 108.0,13.0 107.0,13.0 107.0,12.0
                        </coordinates></LinearRing></outerBoundaryIs></Polygon></Placemark>"""
                        + point("Ho B", "1")), Province.DAK_LAK);

        assertThat(result.created()).extracting(PlotResponse::householdLabel).containsExactly("Ho A", "Ho B");
        assertThat(result.rejected()).extracting(PlotImportResult.Rejection::placemark)
                .containsExactly(longName, "Huge");
        assertThat(result.rejected().get(0).reason()).contains("255");
        assertThat(result.rejected().get(1).reason()).contains("check the coordinates");
        verify(plotRegistrar, times(2)).create(any(), any(), any(), any(), any(), any());
    }

    @Test
    void polygonPlacemark_isRegisteredWithItsComputedArea() {
        when(plotRegistrar.create(any(), any(), any(), any(), any(), any()))
                .thenAnswer(inv -> stored(inv.getArgument(1), inv.getArgument(2)));

        useCase.execute(SELLER, KEY, kml("""
                <Placemark><name>Ho D</name><Polygon><outerBoundaryIs><LinearRing><coordinates>
                108.05,12.66 108.053,12.66 108.053,12.663 108.05,12.663 108.05,12.66
                </coordinates></LinearRing></outerBoundaryIs></Polygon></Placemark>"""), Province.GIA_LAI);

        ArgumentCaptor<PlotGeometry> geometry = ArgumentCaptor.forClass(PlotGeometry.class);
        verify(plotRegistrar).create(eq(SELLER), eq("Ho D"), geometry.capture(), eq(PlotSource.KML_IMPORT),
                isNull(), eq(Province.GIA_LAI));
        assertThat(geometry.getValue().type()).isEqualTo(GeometryType.POLYGON);
        assertThat(geometry.getValue().areaHectares()).isGreaterThan(new BigDecimal("10"));
    }

    @Test
    void fileWithoutPlacemarks_orWithoutProvince_isRefused() {
        assertThatThrownBy(() -> useCase.execute(SELLER, KEY, kml(""), Province.DAK_LAK))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("no Placemark");
        assertThatThrownBy(() -> useCase.execute(SELLER, KEY, kml(point("Ho A", "1")), null))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("declaredProvince");
        verifyNoInteractions(plotRegistrar);
    }

    @Test
    void tooManyPlacemarks_isRefusedBeforeAnyIsStored() {
        String many = point("Ho", "1").repeat(ImportPlotsFromKmlUseCaseImpl.MAX_PLACEMARKS + 1);

        assertThatThrownBy(() -> useCase.execute(SELLER, KEY, kml(many), Province.DAK_LAK))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("split");
        verifyNoInteractions(plotRegistrar);
    }

    @Test
    void noPlacemarkRegistered_isNoPlacemarkImported_andStoresNothing() {
        when(plotRegistrar.create(any(), any(), any(), any(), any(), any()))
                .thenThrow(new PlotLabelExistsException("Ho A"));

        assertThatThrownBy(() -> useCase.execute(SELLER, KEY, kml(point("Ho A", "1") + point("No area", null)),
                Province.DAK_LAK))
                .isInstanceOf(NoPlacemarkImportedException.class)
                .hasFieldOrPropertyWithValue("code", "NO_PLACEMARK_IMPORTED")
                .hasMessageContaining("Ho A: PLOT_LABEL_EXISTS")
                .hasMessageContaining("No area");
        verify(writeKeys, never()).record(any(), any(), any(), anyInt(), any());
        verify(plotRegistrar, never()).checkNewShape(any());
    }

    // D113: a repeat of the request gets the first answer, nothing is registered again
    @Test
    void repeatWithTheSameKey_returnsTheStoredAnswer() {
        PlotImportResult first = new PlotImportResult(List.of(), List.of());
        when(writeKeys.replay(eq(SELLER), eq(KEY), any(), eq(PlotImportResult.class))).thenReturn(Optional.of(first));

        assertThat(useCase.execute(SELLER, KEY, kml(point("Ho A", "1")), Province.DAK_LAK)).isSameAs(first);
        verifyNoInteractions(plotRegistrar);
    }

    @Test
    void sameFileAndProvince_haveTheSameFingerprint_anotherProvinceOrFileDoesNot() {
        when(writeKeys.replay(any(), any(), any(), any())).thenThrow(new IdempotencyKeyReusedException());
        ArgumentCaptor<PlotWriteKeys.Request> keys = ArgumentCaptor.forClass(PlotWriteKeys.Request.class);

        for (Province province : List.of(Province.DAK_LAK, Province.DAK_LAK, Province.GIA_LAI)) {
            assertThatThrownBy(() -> useCase.execute(SELLER, KEY, kml(point("Ho A", "1")), province))
                    .isInstanceOf(IdempotencyKeyReusedException.class);
        }
        assertThatThrownBy(() -> useCase.execute(SELLER, KEY, kml(point("Ho A", "2")), Province.DAK_LAK))
                .isInstanceOf(IdempotencyKeyReusedException.class);

        verify(writeKeys, times(4)).replay(any(), any(), keys.capture(), any());
        List<PlotWriteKeys.Request> sent = keys.getAllValues();
        assertThat(sent.get(0)).isEqualTo(sent.get(1));
        assertThat(sent.get(2).fingerprint()).isNotEqualTo(sent.get(0).fingerprint());
        assertThat(sent.get(3).fingerprint()).isNotEqualTo(sent.get(0).fingerprint());
        assertThat(sent.get(0).operation()).isEqualTo(PlotWriteOperation.REGISTER_PLOT);
        assertThat(sent.get(0).target()).isNull();
    }

    @Test
    void blankOrOverlongKey_isRefused() {
        assertThatThrownBy(() -> useCase.execute(SELLER, " ", kml(point("Ho A", "1")), Province.DAK_LAK))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Idempotency-Key");
        assertThatThrownBy(() -> useCase.execute(SELLER, "k".repeat(256), kml(point("Ho A", "1")), Province.DAK_LAK))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Idempotency-Key");
    }

    // a broken placemark must not claim the household label before its geometry is known to be valid
    @Test
    void invalidPlacemark_doesNotBlockAValidOneOfTheSameHousehold() {
        when(plotRegistrar.create(any(), any(), any(), any(), any(), any()))
                .thenAnswer(inv -> stored(inv.getArgument(1), inv.getArgument(2)));

        PlotImportResult result = useCase.execute(SELLER, KEY, kml(point("Ho A", null) + point("Ho A", "1")),
                Province.DAK_LAK);

        assertThat(result.created()).extracting(PlotResponse::householdLabel).containsExactly("Ho A");
        assertThat(result.created().get(0).areaHectares()).isEqualByComparingTo("1");
        assertThat(result.rejected()).singleElement().satisfies(r -> {
            assertThat(r.placemark()).isEqualTo("Ho A");
            assertThat(r.reason()).contains("area_ha");
        });
    }
}

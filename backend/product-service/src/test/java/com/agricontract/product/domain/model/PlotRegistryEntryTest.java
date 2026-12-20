package com.agricontract.product.domain.model;

import java.util.Set;
import java.util.EnumSet;
import com.agricontract.product.domain.model.vo.ProvinceCheck;
import com.agricontract.product.domain.model.vo.ProvinceAssessment;
import com.agricontract.product.domain.model.vo.PlotShape;
import com.agricontract.product.domain.model.vo.ForestBaselineAssessment;
import com.agricontract.product.domain.model.vo.ForestClass;
import com.agricontract.product.domain.model.vo.ForestOverlap;
import com.agricontract.product.domain.model.vo.GeoRiskCheck;
import com.agricontract.product.domain.model.vo.GeoRiskLevel;
import com.agricontract.product.domain.model.vo.GeoVerificationStatus;
import com.agricontract.product.domain.model.vo.PlotGeometry;
import com.agricontract.product.domain.model.vo.PlotSource;
import com.agricontract.product.domain.model.vo.Province;
import com.agricontract.product.domain.model.vo.RegistryEntryId;
import com.agricontract.product.domain.model.vo.VerificationLevel;
import com.agricontract.product.domain.service.PlotGeometries;
import com.agricontract.product.testsupport.PlotFixtures;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.*;

class PlotRegistryEntryTest {

    private static final Instant T0 = Instant.parse("2026-10-24T01:00:00Z");
    private static final Instant T1 = Instant.parse("2026-10-25T01:00:00Z");

    private static PlotGeometry polygon() {
        return PlotGeometries.polygon(List.of(new double[]{108.05, 12.66}, new double[]{108.053, 12.66},
                new double[]{108.053, 12.663}, new double[]{108.05, 12.66}), List.of());
    }

    private static PlotRegistryEntry checked() {
        return PlotRegistryEntry.reconstruct(new RegistryEntryId("plot-1"), "seller-1", "Ho A", PlotFixtures.point(),
                PlotSource.KML_IMPORT, null, VerificationLevel.SELF_DECLARED, Province.DAK_LAK, false,
                GeoVerificationStatus.CHECKED, GeoRiskLevel.LOW_RISK, T0, null);
    }

    @Test
    void register_startsPendingSelfDeclared_andCannotBackAListingYet() {
        PlotRegistryEntry entry = PlotRegistryEntry.register(new RegistryEntryId("plot-1"), "seller-1", "  Ho A ",
                PlotFixtures.point(), PlotSource.MANUAL_PIN, new BigDecimal("8.5"), Province.DAK_LAK, T0);

        assertThat(entry.getHouseholdLabel()).isEqualTo("Ho A");
        assertThat(entry.getGeoVerificationStatus()).isEqualTo(GeoVerificationStatus.PENDING);
        assertThat(entry.getVerificationLevel()).isEqualTo(VerificationLevel.SELF_DECLARED);
        assertThat(entry.getImportedAt()).isEqualTo(T0);
        assertThat(entry.getGeoCheckStartedAt()).isEqualTo(T0);
        assertThat(entry.canBackListing()).isFalse();
    }

    @Test
    void manualPin_canOnlyDeclareAPoint() {
        assertThatThrownBy(() -> PlotRegistryEntry.register(new RegistryEntryId("plot-1"), "seller-1", "Ho A",
                polygon(), PlotSource.MANUAL_PIN, null, Province.DAK_LAK, T0))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("POINT");
    }

    @Test
    void accuracy_isOnlyForAManualPin() {
        assertThatThrownBy(() -> PlotRegistryEntry.register(new RegistryEntryId("plot-1"), "seller-1", "Ho A",
                polygon(), PlotSource.KML_IMPORT, new BigDecimal("5"), Province.DAK_LAK, T0))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void edit_sameShapeAndProvince_changesNothing() {
        PlotRegistryEntry entry = checked();

        assertThat(entry.edit(PlotFixtures.point(), PlotSource.KML_IMPORT, null, Province.DAK_LAK, T1))
                .isEqualTo(PlotEdit.NONE);

        assertThat(entry.getGeoVerificationStatus()).isEqualTo(GeoVerificationStatus.CHECKED);
        assertThat(entry.getImportedAt()).isEqualTo(T0);
    }

    @Test
    void edit_provinceOnly_keepsTheFinishedGeoCheck() {
        PlotRegistryEntry entry = checked();

        assertThat(entry.edit(PlotFixtures.point(), PlotSource.KML_IMPORT, null, Province.LAM_DONG, T1))
                .isEqualTo(PlotEdit.PROVINCE_ONLY);

        assertThat(entry.getGeoVerificationStatus()).isEqualTo(GeoVerificationStatus.CHECKED);
        assertThat(entry.getGeoRiskLevel()).isEqualTo(GeoRiskLevel.LOW_RISK);
        assertThat(entry.getDeclaredProvince()).isEqualTo(Province.LAM_DONG);
        assertThat(entry.getImportedAt()).isEqualTo(T0);
        assertThat(entry.getGeoCheckStartedAt()).isEqualTo(T0);
    }

    @Test
    void edit_pointToPolygon_restartsTheGeoCheck() {
        PlotRegistryEntry entry = checked();

        assertThat(entry.edit(polygon(), PlotSource.KML_IMPORT, null, Province.DAK_LAK, T1)).isEqualTo(PlotEdit.SHAPE);

        assertThat(entry.getGeometry()).isEqualTo(polygon());
        assertThat(entry.getGeoVerificationStatus()).isEqualTo(GeoVerificationStatus.PENDING);
        assertThat(entry.getGeoRiskLevel()).isNull();
        assertThat(entry.getImportedAt()).isEqualTo(T1);
        // the timeout counts from the new check, not the first registration (D127)
        assertThat(entry.getGeoCheckStartedAt()).isEqualTo(T1);
        // the finished check was for the old shape (#901 geoCheck)
        assertThat(entry.getGeoCheckedAt()).isNull();
        assertThat(entry.canBackListing()).isFalse();
    }

    @Test
    void edit_pointWithAnotherDeclaredArea_isANewShape() {
        PlotRegistryEntry entry = checked();
        PlotGeometry samePinOtherArea = PlotGeometries.point(108.050123, 12.666789, new BigDecimal("2.5"));

        // same coordinates, so the same geometry hash; the D109 circle is another shape (D113)
        assertThat(samePinOtherArea.geometryHash()).isEqualTo(PlotFixtures.point().geometryHash());
        assertThat(entry.edit(samePinOtherArea, PlotSource.MANUAL_PIN, null, Province.DAK_LAK, T1))
                .isEqualTo(PlotEdit.SHAPE);
        assertThat(entry.getGeoVerificationStatus()).isEqualTo(GeoVerificationStatus.PENDING);
    }

    @Test
    void polygonToPin_isAllowed() {
        PlotRegistryEntry entry = pending();

        assertThat(entry.edit(PlotFixtures.point(), PlotSource.MANUAL_PIN, new BigDecimal("5"), Province.DAK_LAK, T1))
                .isEqualTo(PlotEdit.SHAPE);
        assertThat(entry.getSource()).isEqualTo(PlotSource.MANUAL_PIN);
    }

    @Test
    void deletedPlot_cannotBeEditedOrDeletedAgain() {
        PlotRegistryEntry entry = checked();

        entry.delete(T1);

        assertThat(entry.isDeleted()).isTrue();
        assertThat(entry.getDeletedAt()).isEqualTo(T1);
        assertThatThrownBy(() -> entry.edit(polygon(), PlotSource.KML_IMPORT, null, Province.DAK_LAK, T1))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> entry.delete(T1)).isInstanceOf(IllegalStateException.class);
    }

    private static PlotRegistryEntry pending() {
        return PlotRegistryEntry.register(new RegistryEntryId("plot-1"), "seller-1", "Ho A", polygon(),
                PlotSource.KML_IMPORT, null, Province.DAK_LAK, T0);
    }

    private static ForestBaselineAssessment assessment(ForestOverlap... overlaps) {
        return new ForestBaselineAssessment("natural-forests-2020-v1", List.of(overlaps));
    }

    @Test
    void geoCheck_naturalForestOverlap_isHighRisk_andStillCanBackAListing() {
        PlotRegistryEntry entry = pending();

        GeoRiskCheck check = entry.recordGeoCheck(assessment(
                new ForestOverlap("nf-2", ForestClass.NATURAL_FOREST), new ForestOverlap("amb-1", ForestClass.AMBIGUOUS)),
                T1);

        assertThat(entry.getGeoVerificationStatus()).isEqualTo(GeoVerificationStatus.CHECKED);
        assertThat(entry.getGeoRiskLevel()).isEqualTo(GeoRiskLevel.HIGH_RISK);
        assertThat(entry.getGeoCheckedAt()).isEqualTo(T1);
        // a risk signal, not a rejection
        assertThat(entry.canBackListing()).isTrue();
        assertThat(check).isEqualTo(new GeoRiskCheck(new RegistryEntryId("plot-1"), PlotShape.of(polygon()),
                "natural-forests-2020-v1", GeoRiskLevel.HIGH_RISK, List.of("amb-1", "nf-2"), T1));
    }

    @Test
    void geoCheck_ambiguousOnlyOverlap_isInconclusive_noOverlap_isLowRisk() {
        PlotRegistryEntry ambiguous = pending();
        ambiguous.recordGeoCheck(assessment(new ForestOverlap("amb-1", ForestClass.AMBIGUOUS)), T1);
        assertThat(ambiguous.getGeoRiskLevel()).isEqualTo(GeoRiskLevel.INCONCLUSIVE);

        PlotRegistryEntry clear = pending();
        GeoRiskCheck check = clear.recordGeoCheck(assessment(), T1);
        assertThat(clear.getGeoRiskLevel()).isEqualTo(GeoRiskLevel.LOW_RISK);
        assertThat(check.matchedBaselineAreaIds()).isEmpty();
    }

    @Test
    void geoCheck_onlyAppliesToAPendingPlot() {
        PlotRegistryEntry entry = checked();

        assertThatThrownBy(() -> entry.recordGeoCheck(assessment(), T1))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("PENDING");
        assertThat(entry.getGeoRiskLevel()).isEqualTo(GeoRiskLevel.LOW_RISK);
    }

    @Test
    void unverifiedAndChecked_canBackAListing() {
        assertThat(checked().canBackListing()).isTrue();
        PlotRegistryEntry unverified = PlotRegistryEntry.reconstruct(new RegistryEntryId("plot-2"), "seller-1",
                "Ho B", PlotFixtures.point(), PlotSource.KML_IMPORT, null, VerificationLevel.SELF_DECLARED,
                Province.DAK_LAK, false, GeoVerificationStatus.UNVERIFIED, null, T0, null);
        assertThat(unverified.canBackListing()).isTrue();
    }

    @Test
    void normalizeLabel_makesNfcAndNfdEqual_butKeepsDiacritics() {
        String nfd = java.text.Normalizer.normalize("Hộ Lê Văn A", java.text.Normalizer.Form.NFD);

        assertThat(nfd).isNotEqualTo("Hộ Lê Văn A");
        assertThat(PlotRegistryEntry.normalizeLabel(nfd)).isEqualTo("Hộ Lê Văn A");
        assertThat(PlotRegistryEntry.normalizeLabel("Hồ")).isNotEqualTo(PlotRegistryEntry.normalizeLabel("Hổ"));
    }

    @Test
    void normalizeLabel_over255Characters_isRejected_countedAfterNfc() {
        assertThat(PlotRegistryEntry.normalizeLabel("a".repeat(255))).hasSize(255);
        assertThatThrownBy(() -> PlotRegistryEntry.normalizeLabel("a".repeat(256)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("255");
        // 255 "ộ" are 765 chars in NFD but 255 characters as stored
        String nfd = java.text.Normalizer.normalize("ộ".repeat(255), java.text.Normalizer.Form.NFD);
        assertThat(nfd.length()).isGreaterThan(255);
        assertThat(PlotRegistryEntry.normalizeLabel(nfd)).hasSize(255);
        assertThatThrownBy(() -> PlotRegistryEntry.register(new RegistryEntryId("plot-1"), "seller-1",
                "a".repeat(256), PlotFixtures.point(), PlotSource.KML_IMPORT, null, Province.DAK_LAK, T0))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void ownership() {
        assertThat(checked().isOwnedBy("seller-1")).isTrue();
        assertThat(checked().isOwnedBy("seller-2")).isFalse();
    }

    // ---------- province cross-check (design §2.2.2, D107) ----------

    @Test
    void provinceCheck_flagsCoordinatesOutsideTheDeclaredProvince_andReturnsItsAuditRecord() {
        PlotRegistryEntry entry = checked();

        ProvinceCheck check = entry.recordProvinceCheck(
                new ProvinceAssessment("free-gis-data-34-2025-07", EnumSet.of(Province.LAM_DONG)), T1);

        assertThat(entry.isProvinceMismatch()).isTrue();
        assertThat(check.mismatch()).isTrue();
        assertThat(check.registryEntryId().value()).isEqualTo("plot-1");
        assertThat(check.shape()).isEqualTo(PlotShape.of(PlotFixtures.point()));
        assertThat(check.declaredProvince()).isEqualTo(Province.DAK_LAK);
        assertThat(check.matchedProvinces()).containsExactly(Province.LAM_DONG);
        assertThat(check.datasetVersion()).isEqualTo("free-gis-data-34-2025-07");
        assertThat(check.checkedAt()).isEqualTo(T1);
        // a review signal only: the geo check and listing eligibility are untouched
        assertThat(entry.getGeoVerificationStatus()).isEqualTo(GeoVerificationStatus.CHECKED);
        assertThat(entry.canBackListing()).isTrue();
    }

    @Test
    void provinceCheck_matchesWhenTheDeclaredProvinceIsOneOfThoseTouched() {
        PlotRegistryEntry entry = checked();

        ProvinceCheck check = entry.recordProvinceCheck(new ProvinceAssessment("v1",
                EnumSet.of(Province.DAK_LAK, Province.LAM_DONG)), T1);

        assertThat(check.mismatch()).isFalse();
        assertThat(entry.isProvinceMismatch()).isFalse();
    }

    @Test
    void provinceOnlyEdit_orNewShape_clearsTheFlagOfThePreviousInput() {
        PlotRegistryEntry provinceOnly = checked();
        provinceOnly.recordProvinceCheck(new ProvinceAssessment("v1", EnumSet.of(Province.LAM_DONG)), T0);
        PlotRegistryEntry reshaped = checked();
        reshaped.recordProvinceCheck(new ProvinceAssessment("v1", EnumSet.of(Province.LAM_DONG)), T0);

        provinceOnly.edit(PlotFixtures.point(), PlotSource.KML_IMPORT, null, Province.LAM_DONG, T1);
        reshaped.edit(polygon(), PlotSource.KML_IMPORT, null, Province.DAK_LAK, T1);

        assertThat(provinceOnly.isProvinceMismatch()).isFalse();
        assertThat(reshaped.isProvinceMismatch()).isFalse();
    }

    // ---------- UC11 field photo and D113: the photo belongs to the shape it was checked against ----------

    @Test
    void fieldPhoto_thenNewShape_isNoLongerVerified() {
        PlotRegistryEntry entry = checked();
        assertThat(entry.fieldPhotoVerified(entry.shape(), T0)).isTrue();

        entry.edit(polygon(), PlotSource.KML_IMPORT, null, Province.DAK_LAK, T1);

        assertThat(entry.getFieldPhotoVerifiedAt()).isNull();
    }

    @Test
    void fieldPhoto_thenProvinceOnlyEdit_staysVerified() {
        PlotRegistryEntry entry = checked();
        entry.fieldPhotoVerified(entry.shape(), T0);

        entry.edit(PlotFixtures.point(), PlotSource.KML_IMPORT, null, Province.LAM_DONG, T1);

        assertThat(entry.getFieldPhotoVerifiedAt()).isEqualTo(T0);
    }

    @Test
    void fieldPhotoCheckedAgainstAnOldShape_verifiesNothing() {
        PlotRegistryEntry entry = checked();
        PlotShape photographed = entry.shape();
        entry.edit(polygon(), PlotSource.KML_IMPORT, null, Province.DAK_LAK, T1);

        assertThat(entry.fieldPhotoVerified(photographed, T1)).isFalse();

        assertThat(entry.getFieldPhotoVerifiedAt()).isNull();
    }

    @Test
    void provinceAssessment_needsAtLeastOneProvince_soMissingDataIsNeverAMismatch() {
        assertThatThrownBy(() -> new ProvinceAssessment("v1", Set.of()))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ProvinceAssessment(" ", Set.of(Province.DAK_LAK)))
                .isInstanceOf(IllegalArgumentException.class);
    }
}

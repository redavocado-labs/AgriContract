package com.agricontract.product.domain.model;

import com.agricontract.product.domain.model.vo.CadastralExtractStatus;
import com.agricontract.product.domain.model.vo.ForestBaselineAssessment;
import com.agricontract.product.domain.model.vo.GeoRiskCheck;
import com.agricontract.product.domain.model.vo.GeoRiskLevel;
import com.agricontract.product.domain.model.vo.GeoVerificationStatus;
import com.agricontract.product.domain.model.vo.GeometryType;
import com.agricontract.product.domain.model.vo.PlotGeometry;
import com.agricontract.product.domain.model.vo.PlotShape;
import com.agricontract.product.domain.model.vo.PlotSource;
import com.agricontract.product.domain.model.vo.Province;
import com.agricontract.product.domain.model.vo.ProvinceAssessment;
import com.agricontract.product.domain.model.vo.ProvinceCheck;
import com.agricontract.product.domain.model.vo.RegistryEntryId;
import com.agricontract.product.domain.model.vo.VerificationLevel;
import lombok.Getter;

import java.math.BigDecimal;
import java.text.Normalizer;
import java.time.Instant;

// Aggregate Root — one plot of one member household, owned by the seller, reused across listings (design §2.1).
// The household label is fixed at registration; the shape and declared province change only through an edit (D111).
// Geo check: PENDING → CHECKED | UNVERIFIED; a shape change starts it again at PENDING, and so does the forest
// baseline loader for an UNVERIFIED plot inside its new coverage (SQL, D127).
// Province cross-check: a review signal after every registration and edit, never a block (design §2.2.2).
@Getter
public class PlotRegistryEntry {

    // household_label VARCHAR(255) utf8mb4 counts characters, i.e. code points
    public static final int MAX_LABEL_LENGTH = 255;

    private RegistryEntryId registryEntryId;
    private String sellerId;
    private String householdLabel;
    private PlotGeometry geometry;
    private PlotSource source;
    // MANUAL_PIN only (browser coords.accuracy); a UI warning, never a block
    private BigDecimal accuracyMeters;
    private VerificationLevel verificationLevel;
    private Province declaredProvince;
    // the coordinates fall outside declaredProvince; FALSE also while no boundary data could answer
    private boolean provinceMismatch;
    private GeoVerificationStatus geoVerificationStatus;
    // set only when geoVerificationStatus = CHECKED
    private GeoRiskLevel geoRiskLevel;
    // registration or last shape change, not the first registration
    private Instant importedAt;
    // when the current geo check started: registration, a shape edit, or the forest baseline loader's re-check of an
    // UNVERIFIED plot (D127). geoVerificationTimeoutHours counts from it.
    private Instant geoCheckStartedAt;
    // when the current geo check finished (CHECKED or UNVERIFIED, #901 MyPlotDetail.geoCheck.checkedAt); null while
    // PENDING, and for older rows whose finish time is not known
    private Instant geoCheckedAt;
    // soft delete (D113); null while the plot is live
    private Instant deletedAt;
    // UC10: the extract in force (newest READY upload) and the scan status of the latest upload; both null until the
    // first upload. Only a READY extract makes the plot CADASTRAL_BACKED.
    private String cadastralExtractFileId;
    private CadastralExtractStatus cadastralExtractStatus;
    // UC11: when an in-plot field photo passed the scan; shown next to, never instead of, the risk label
    private Instant fieldPhotoVerifiedAt;

    private PlotRegistryEntry() {
    }

    public static PlotRegistryEntry register(RegistryEntryId registryEntryId, String sellerId, String householdLabel,
                                             PlotGeometry geometry, PlotSource source, BigDecimal accuracyMeters,
                                             Province declaredProvince, Instant now) {
        if (registryEntryId == null) throw new IllegalArgumentException("registryEntryId must not be null");
        if (sellerId == null || sellerId.isBlank()) throw new IllegalArgumentException("sellerId must not be blank");
        if (householdLabel == null || householdLabel.isBlank())
            throw new IllegalArgumentException("householdLabel must not be blank");

        PlotRegistryEntry entry = new PlotRegistryEntry();
        entry.registryEntryId = registryEntryId;
        entry.sellerId = sellerId;
        entry.householdLabel = normalizeLabel(householdLabel);
        entry.verificationLevel = VerificationLevel.SELF_DECLARED;
        entry.apply(geometry, source, accuracyMeters, declaredProvince, now);
        entry.geoVerificationStatus = GeoVerificationStatus.PENDING;
        entry.geoCheckStartedAt = now;
        return entry;
    }

    public static PlotRegistryEntry reconstruct(RegistryEntryId registryEntryId, String sellerId, String householdLabel,
                                                PlotGeometry geometry, PlotSource source, BigDecimal accuracyMeters,
                                                VerificationLevel verificationLevel, Province declaredProvince,
                                                boolean provinceMismatch, GeoVerificationStatus geoVerificationStatus,
                                                GeoRiskLevel geoRiskLevel, Instant importedAt, Instant deletedAt) {
        PlotRegistryEntry entry = new PlotRegistryEntry();
        entry.registryEntryId = registryEntryId;
        entry.sellerId = sellerId;
        entry.householdLabel = householdLabel;
        entry.geometry = geometry;
        entry.source = source;
        entry.accuracyMeters = accuracyMeters;
        entry.verificationLevel = verificationLevel;
        entry.declaredProvince = declaredProvince;
        entry.provinceMismatch = provinceMismatch;
        entry.geoVerificationStatus = geoVerificationStatus;
        entry.geoRiskLevel = geoRiskLevel;
        entry.importedAt = importedAt;
        // equal unless the forest baseline loader restarted the check (D127)
        entry.geoCheckStartedAt = importedAt;
        entry.deletedAt = deletedAt;
        return entry;
    }

    public static PlotRegistryEntry reconstruct(RegistryEntryId registryEntryId, String sellerId, String householdLabel,
                                                PlotGeometry geometry, PlotSource source, BigDecimal accuracyMeters,
                                                VerificationLevel verificationLevel, Province declaredProvince,
                                                boolean provinceMismatch, GeoVerificationStatus geoVerificationStatus,
                                                GeoRiskLevel geoRiskLevel, Instant importedAt, Instant deletedAt,
                                                String cadastralExtractFileId,
                                                CadastralExtractStatus cadastralExtractStatus,
                                                Instant fieldPhotoVerifiedAt, Instant geoCheckStartedAt) {
        PlotRegistryEntry entry = reconstruct(registryEntryId, sellerId, householdLabel, geometry, source,
                accuracyMeters, verificationLevel, declaredProvince, provinceMismatch, geoVerificationStatus,
                geoRiskLevel, importedAt, deletedAt);
        entry.cadastralExtractFileId = cadastralExtractFileId;
        entry.cadastralExtractStatus = cadastralExtractStatus;
        entry.fieldPhotoVerifiedAt = fieldPhotoVerifiedAt;
        entry.geoCheckStartedAt = geoCheckStartedAt;
        return entry;
    }

    public static PlotRegistryEntry reconstruct(RegistryEntryId registryEntryId, String sellerId, String householdLabel,
                                                PlotGeometry geometry, PlotSource source, BigDecimal accuracyMeters,
                                                VerificationLevel verificationLevel, Province declaredProvince,
                                                boolean provinceMismatch, GeoVerificationStatus geoVerificationStatus,
                                                GeoRiskLevel geoRiskLevel, Instant importedAt, Instant deletedAt,
                                                String cadastralExtractFileId,
                                                CadastralExtractStatus cadastralExtractStatus,
                                                Instant fieldPhotoVerifiedAt, Instant geoCheckStartedAt,
                                                Instant geoCheckedAt) {
        PlotRegistryEntry entry = reconstruct(registryEntryId, sellerId, householdLabel, geometry, source,
                accuracyMeters, verificationLevel, declaredProvince, provinceMismatch, geoVerificationStatus,
                geoRiskLevel, importedAt, deletedAt, cadastralExtractFileId, cadastralExtractStatus,
                fieldPhotoVerifiedAt, geoCheckStartedAt);
        entry.geoCheckedAt = geoCheckedAt;
        return entry;
    }

    /** UC11: only a plot the forest baseline labelled HIGH_RISK or INCONCLUSIVE may ask for a re-evaluation. */
    public boolean acceptsFieldPhoto() {
        return geoRiskLevel == GeoRiskLevel.HIGH_RISK || geoRiskLevel == GeoRiskLevel.INCONCLUSIVE;
    }

    /**
     * UC11: an accepted field photo passed file-service's scan. The risk label stays as it is. A photo checked against
     * an earlier shape verifies nothing (D113), like a forest-baseline answer for an old hash.
     *
     * @param checkedShape the shape the photo was checked against
     * @return whether the plot is now marked verified
     */
    public boolean fieldPhotoVerified(PlotShape checkedShape, Instant at) {
        if (checkedShape == null) throw new IllegalArgumentException("checkedShape must not be null");
        if (at == null) throw new IllegalArgumentException("at must not be null");
        if (!checkedShape.equals(shape())) {
            return false;
        }
        this.fieldPhotoVerifiedAt = at;
        return true;
    }

    /** UC10: a new extract was stored and waits for file-service's scan; the extract in force does not change. */
    public void cadastralExtractUploaded() {
        this.cadastralExtractStatus = CadastralExtractStatus.PENDING_SCAN;
    }

    /**
     * UC10: file-service scanned one of the plot's extracts.
     *
     * @param newest whether {@code fileId} is newer than the extract in force (or there is none): only then does it
     *               replace it, so a late READY of an older upload never undoes a newer extract
     * @param latest whether {@code fileId} is the plot's latest upload: only its result is the status shown
     */
    public void cadastralExtractScanned(String fileId, boolean ready, boolean newest, boolean latest) {
        if (fileId == null || fileId.isBlank()) throw new IllegalArgumentException("fileId must not be blank");
        if (ready && newest) {
            this.cadastralExtractFileId = fileId;
            this.verificationLevel = VerificationLevel.CADASTRAL_BACKED;
        }
        if (latest) {
            // a rejected file leaves the verification level and the extract in force as they were (MSG23)
            this.cadastralExtractStatus = ready ? CadastralExtractStatus.ACCEPTED : CadastralExtractStatus.REJECTED;
        }
    }

    /**
     * Seller's edit of the shape or declared province (updatePlot, D111/D113). The label never changes. The shape is
     * unchanged when the geometry hash and the area are equal (for a POINT the area is its D109 circle; for a
     * polygon it follows from the geometry). A new shape starts the geo check again and drops the field photo, which
     * was checked against the old shape; a province-only edit keeps both.
     * Listings keep the copy they took (design §2.4). Callers refuse the edit while the plot has an open review.
     *
     * @return what changed; {@link PlotEdit#NONE} leaves the entry untouched
     */
    public PlotEdit edit(PlotGeometry geometry, PlotSource source, BigDecimal accuracyMeters,
                         Province declaredProvince, Instant now) {
        requireLive();
        if (geometry == null) throw new IllegalArgumentException("geometry must not be null");
        if (declaredProvince == null) throw new IllegalArgumentException("declaredProvince must not be null");
        boolean shapeChanged = !PlotShape.of(geometry).equals(shape());
        boolean provinceChanged = declaredProvince != this.declaredProvince;
        if (shapeChanged) {
            apply(geometry, source, accuracyMeters, declaredProvince, now);
            this.geoVerificationStatus = GeoVerificationStatus.PENDING;
            this.geoRiskLevel = null;
            this.geoCheckStartedAt = now;
            this.geoCheckedAt = null;
            this.fieldPhotoVerifiedAt = null;
            return PlotEdit.SHAPE;
        }
        if (provinceChanged) {
            this.declaredProvince = declaredProvince;
            // the previous answer was for the previous province; the province check runs again for this one
            this.provinceMismatch = false;
            return PlotEdit.PROVINCE_ONLY;
        }
        return PlotEdit.NONE;
    }

    /** The current shape (D113): its reviews and its forest-baseline result belong to it. */
    public PlotShape shape() {
        return PlotShape.of(geometry);
    }

    /** Soft delete (deletePlot, D113): the row and its history stay. Callers refuse it while a review is open. */
    public void delete(Instant now) {
        requireLive();
        if (now == null) throw new IllegalArgumentException("now must not be null");
        this.deletedAt = now;
    }

    public boolean isDeleted() {
        return deletedAt != null;
    }

    private void requireLive() {
        if (isDeleted()) {
            throw new IllegalStateException("Plot " + registryEntryId.value() + " is deleted");
        }
    }

    /**
     * Applies the forest-baseline answer for the current geometry: PENDING → CHECKED with its risk level. The level
     * is a label for buyers only; a HIGH_RISK plot can still back a listing (design §2.2.4).
     *
     * @return the audit record of this check
     */
    public GeoRiskCheck recordGeoCheck(ForestBaselineAssessment assessment, Instant checkedAt) {
        if (assessment == null) throw new IllegalArgumentException("assessment must not be null");
        if (checkedAt == null) throw new IllegalArgumentException("checkedAt must not be null");
        if (geoVerificationStatus != GeoVerificationStatus.PENDING) {
            throw new IllegalStateException("Plot " + registryEntryId.value() + " is " + geoVerificationStatus
                    + ", only a PENDING plot takes a geo check result");
        }
        this.geoVerificationStatus = GeoVerificationStatus.CHECKED;
        this.geoRiskLevel = assessment.riskLevel();
        this.geoCheckedAt = checkedAt;
        return new GeoRiskCheck(registryEntryId, shape(), assessment.datasetVersion(), geoRiskLevel,
                assessment.matchedBaselineAreaIds(), checkedAt);
    }

    /**
     * Applies the province cross-check for the current shape and declared province (design §2.2.2): flags the entry
     * when the coordinates intersect no part of the declared province. Non-blocking and per entry only; a listing
     * keeps the copy it took (design §2.4).
     *
     * @return the audit record of this check
     */
    public ProvinceCheck recordProvinceCheck(ProvinceAssessment assessment, Instant checkedAt) {
        if (assessment == null) throw new IllegalArgumentException("assessment must not be null");
        if (checkedAt == null) throw new IllegalArgumentException("checkedAt must not be null");
        this.provinceMismatch = assessment.mismatches(declaredProvince);
        return new ProvinceCheck(registryEntryId, shape(), assessment.datasetVersion(), declaredProvince,
                assessment.sortedProvinces(), provinceMismatch, checkedAt);
    }

    // A PENDING plot cannot back a listing yet: the listing would go live before its forest risk is known (§2.2.4).
    // Any outcome may, HIGH_RISK included: the risk level never rejects on its own.
    public boolean canBackListing() {
        return geoVerificationStatus != GeoVerificationStatus.PENDING;
    }

    public boolean isOwnedBy(String sellerId) {
        return this.sellerId.equals(sellerId);
    }

    /**
     * The household match key. KML tools differ in Unicode form (NFC vs NFD) for Vietnamese diacritics, so
     * "Hộ Lê Văn A" from two exports must compare equal; diacritics themselves stay significant.
     * The length is checked after NFC, the form that is stored.
     */
    public static String normalizeLabel(String householdLabel) {
        String label = Normalizer.normalize(householdLabel.trim(), Normalizer.Form.NFC);
        if (label.codePointCount(0, label.length()) > MAX_LABEL_LENGTH) {
            throw new IllegalArgumentException("Household label is longer than " + MAX_LABEL_LENGTH + " characters");
        }
        return label;
    }

    private void apply(PlotGeometry geometry, PlotSource source, BigDecimal accuracyMeters,
                       Province declaredProvince, Instant now) {
        if (geometry == null) throw new IllegalArgumentException("geometry must not be null");
        if (source == null) throw new IllegalArgumentException("source must not be null");
        if (declaredProvince == null) throw new IllegalArgumentException("declaredProvince must not be null");
        if (now == null) throw new IllegalArgumentException("now must not be null");
        if (source == PlotSource.MANUAL_PIN && geometry.type() != GeometryType.POINT) {
            throw new IllegalArgumentException("A manual pin can only declare a POINT plot");
        }
        if (accuracyMeters != null && (source != PlotSource.MANUAL_PIN || accuracyMeters.signum() < 0)) {
            throw new IllegalArgumentException("accuracyMeters is only for a manual pin and must not be negative");
        }
        this.geometry = geometry;
        this.source = source;
        this.accuracyMeters = accuracyMeters;
        this.declaredProvince = declaredProvince;
        // the previous answer was for the previous input; the province check runs again for the new one
        this.provinceMismatch = false;
        this.importedAt = now;
    }
}

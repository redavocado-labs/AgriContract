package com.agricontract.product.application.dto;

import com.agricontract.product.application.dto.MyPlotDetail.NextAction;
import com.agricontract.product.domain.model.PlotRegistryEntry;
import com.agricontract.product.domain.model.vo.CadastralExtractStatus;
import com.agricontract.product.domain.model.vo.GeoRiskLevel;
import com.agricontract.product.domain.model.vo.GeoVerificationStatus;
import com.agricontract.product.domain.model.vo.PlotSource;
import com.agricontract.product.domain.model.vo.Province;
import com.agricontract.product.domain.model.vo.RegistryEntryId;
import com.agricontract.product.domain.model.vo.VerificationLevel;
import com.agricontract.product.testsupport.PlotFixtures;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

/** MyPlotDetail.geoCheck and nextAction (answer Q6 on #901): first match wins. */
class MyPlotDetailTest {

    private static final Instant STARTED = Instant.parse("2026-12-01T03:00:00Z");
    private static final Instant FINISHED = Instant.parse("2026-12-01T04:00:00Z");

    private static PlotRegistryEntry plot(GeoVerificationStatus status, GeoRiskLevel level, boolean provinceMismatch,
                                          String extractFileId, Instant fieldPhotoAt, Instant checkedAt) {
        return PlotRegistryEntry.reconstruct(new RegistryEntryId("plot-1"), "seller-1", "Ho A", PlotFixtures.point(),
                PlotSource.MANUAL_PIN, null, VerificationLevel.SELF_DECLARED, Province.DAK_LAK, provinceMismatch,
                status, level, STARTED, null, extractFileId,
                extractFileId == null ? null : CadastralExtractStatus.ACCEPTED, fieldPhotoAt, STARTED, checkedAt);
    }

    private static PlotRegistryEntry checked(GeoRiskLevel level) {
        return plot(GeoVerificationStatus.CHECKED, level, false, null, null, FINISHED);
    }

    @Test
    void pending_waits_withoutGeoCheck_evenWithAProvinceMismatch() {
        PlotRegistryEntry plot = plot(GeoVerificationStatus.PENDING, null, true, null, null, null);

        assertThat(MyPlotDetail.nextAction(plot)).isEqualTo(NextAction.WAIT);
        assertThat(MyPlotDetail.geoCheck(plot)).isNull();
    }

    @Test
    void provinceMismatch_comesBeforeTheEvidenceActions() {
        assertThat(MyPlotDetail.nextAction(plot(GeoVerificationStatus.CHECKED, GeoRiskLevel.HIGH_RISK, true, null,
                null, FINISHED))).isEqualTo(NextAction.FIX_PROVINCE);
    }

    @Test
    void highRisk_asksForAnExtract_untilOneIsReady() {
        assertThat(MyPlotDetail.nextAction(checked(GeoRiskLevel.HIGH_RISK))).isEqualTo(NextAction.UPLOAD_EXTRACT);
        assertThat(MyPlotDetail.nextAction(plot(GeoVerificationStatus.CHECKED, GeoRiskLevel.HIGH_RISK, false,
                "file-1", null, FINISHED))).isEqualTo(NextAction.NONE);
    }

    @Test
    void inconclusive_asksForAFieldPhoto_untilOneIsVerified() {
        assertThat(MyPlotDetail.nextAction(checked(GeoRiskLevel.INCONCLUSIVE)))
                .isEqualTo(NextAction.TAKE_FIELD_PHOTO);
        assertThat(MyPlotDetail.nextAction(plot(GeoVerificationStatus.CHECKED, GeoRiskLevel.INCONCLUSIVE, false,
                null, FINISHED, FINISHED))).isEqualTo(NextAction.NONE);
    }

    @Test
    void lowRiskAndUnverified_needNothing() {
        assertThat(MyPlotDetail.nextAction(checked(GeoRiskLevel.LOW_RISK))).isEqualTo(NextAction.NONE);
        assertThat(MyPlotDetail.nextAction(plot(GeoVerificationStatus.UNVERIFIED, null, false, null, null,
                FINISHED))).isEqualTo(NextAction.NONE);
    }

    @Test
    void geoCheck_levelCheckedAtAndOneSentencePerLevel() {
        assertThat(MyPlotDetail.geoCheck(checked(GeoRiskLevel.LOW_RISK))).isEqualTo(new MyPlotDetail.GeoCheck(
                GeoRiskLevel.LOW_RISK, FINISHED, "Lô không nằm trong vùng rừng tự nhiên năm 2020."));
        assertThat(MyPlotDetail.geoCheck(checked(GeoRiskLevel.HIGH_RISK)).explanation()).isEqualTo(
                "Lô chạm vùng rừng tự nhiên năm 2020. Cần trích lục địa chính để chứng minh quyền sử dụng đất.");
        assertThat(MyPlotDetail.geoCheck(checked(GeoRiskLevel.INCONCLUSIVE)).explanation())
                .isEqualTo("Ảnh vệ tinh chưa đủ để kết luận. Cần ảnh chụp tại lô có toạ độ.");
        assertThat(MyPlotDetail.geoCheck(plot(GeoVerificationStatus.UNVERIFIED, null, false, null, null, FINISHED)))
                .isEqualTo(new MyPlotDetail.GeoCheck(null, FINISHED,
                        "Chưa kiểm tra được do lỗi tạm thời. Hệ thống sẽ thử lại."));
    }

    @Test
    void geoCheck_withoutAKnownFinishTime_usesWhenTheCheckStarted() {
        assertThat(MyPlotDetail.geoCheck(plot(GeoVerificationStatus.UNVERIFIED, null, false, null, null, null))
                .checkedAt()).isEqualTo(STARTED);
    }
}

package com.agricontract.product.application.dto;

import com.agricontract.product.domain.model.PlotRegistryEntry;
import com.agricontract.product.domain.model.vo.GeoRiskLevel;
import com.agricontract.product.domain.model.vo.GeoVerificationStatus;
import com.agricontract.product.domain.model.vo.ListingStatus;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * MyPlotDetail (supplementary-services-api.yaml, getMyPlot, #901): the seller's plot, its GeoJSON geometry
 * (WGS84 long-lat), the listings that use it, why it got its geo label ({@code geoCheck}) and what the seller should
 * do next ({@code nextAction}).
 */
public record MyPlotDetail(GeoCheck geoCheck, NextAction nextAction, PlotRegistryItem item,
                           Map<String, Object> geoJson, List<PlotListing> listings) {

    public record PlotListing(String listingId, String productName, ListingStatus status) {
    }

    /** level is null for UNVERIFIED. */
    public record GeoCheck(GeoRiskLevel level, Instant checkedAt, String explanation) {
    }

    public enum NextAction {
        NONE, WAIT, UPLOAD_EXTRACT, TAKE_FIELD_PHOTO, FIX_PROVINCE
    }

    public static MyPlotDetail of(PlotRegistryEntry plot, PlotRegistryItem item, Map<String, Object> geoJson,
                                  List<PlotListing> listings) {
        return new MyPlotDetail(geoCheck(plot), nextAction(plot), item, geoJson, listings);
    }

    // null while PENDING; level is geoRiskLevel and checkedAt is when the geo check finished (answer Q6 on #901)
    static GeoCheck geoCheck(PlotRegistryEntry plot) {
        if (plot.getGeoVerificationStatus() == GeoVerificationStatus.PENDING) {
            return null;
        }
        // a row the V17 backfill could not date keeps the time its check started
        Instant checkedAt = plot.getGeoCheckedAt() != null ? plot.getGeoCheckedAt() : plot.getGeoCheckStartedAt();
        GeoRiskLevel level = plot.getGeoVerificationStatus() == GeoVerificationStatus.CHECKED
                ? plot.getGeoRiskLevel() : null;
        return new GeoCheck(level, checkedAt, explanation(level));
    }

    private static String explanation(GeoRiskLevel level) {
        if (level == null) {
            return "Chưa kiểm tra được do lỗi tạm thời. Hệ thống sẽ thử lại.";
        }
        return switch (level) {
            case LOW_RISK -> "Lô không nằm trong vùng rừng tự nhiên năm 2020.";
            case HIGH_RISK -> "Lô chạm vùng rừng tự nhiên năm 2020. Cần trích lục địa chính để chứng minh quyền sử dụng đất.";
            case INCONCLUSIVE -> "Ảnh vệ tinh chưa đủ để kết luận. Cần ảnh chụp tại lô có toạ độ.";
        };
    }

    // first match wins (answer Q6 on #901). The extract in force is the newest READY one; a field photo counts once it
    // passed the scan for the current shape.
    static NextAction nextAction(PlotRegistryEntry plot) {
        if (plot.getGeoVerificationStatus() == GeoVerificationStatus.PENDING) {
            return NextAction.WAIT;
        }
        if (plot.isProvinceMismatch()) {
            return NextAction.FIX_PROVINCE;
        }
        if (plot.getGeoRiskLevel() == GeoRiskLevel.HIGH_RISK && plot.getCadastralExtractFileId() == null) {
            return NextAction.UPLOAD_EXTRACT;
        }
        if (plot.getGeoRiskLevel() == GeoRiskLevel.INCONCLUSIVE && plot.getFieldPhotoVerifiedAt() == null) {
            return NextAction.TAKE_FIELD_PHOTO;
        }
        return NextAction.NONE;
    }
}

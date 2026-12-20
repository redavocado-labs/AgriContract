package com.agricontract.product.infrastructure.persistence.repository;

import com.agricontract.product.domain.model.vo.GeoRiskLevel;
import com.agricontract.product.domain.model.vo.GeoVerificationStatus;
import com.agricontract.product.domain.model.vo.PlotReviewStatus;
import com.agricontract.product.domain.model.vo.Province;
import com.agricontract.product.infrastructure.persistence.entity.PlotRegistryEntryJpaEntity;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface PlotRegistryEntryJpaRepository extends JpaRepository<PlotRegistryEntryJpaEntity, String> {

    // a deleted plot no longer holds its label (D113)
    Optional<PlotRegistryEntryJpaEntity> findBySellerIdAndHouseholdLabelAndDeletedAtIsNull(String sellerId,
                                                                                          String householdLabel);

    // live plots only (D113)
    List<PlotRegistryEntryJpaEntity> findBySellerIdAndDeletedAtIsNullOrderByImportedAtDescRegistryEntryIdAsc(
            String sellerId, Pageable pageable);

    long countBySellerIdAndDeletedAtIsNull(String sellerId);

    // listMyPlots with its optional filters (#901); labelPattern is a LIKE pattern with ! as the escape character.
    // reviewStatus (Q7): the latest review on the plot's current shape (D113) has that status. Latest is what
    // PlotReviewRepository.findLatestOn picks: an open review first, then the most recently opened, then the smallest
    // review id. A review's area is set for a POINT only, as in PlotShape.
    @Query("""
            select e from PlotRegistryEntryJpaEntity e
            where e.sellerId = :sellerId and e.deletedAt is null
              and (:status is null or e.geoVerificationStatus = :status)
              and (:risk is null or e.geoRiskLevel = :risk)
              and (:labelPattern is null or lower(e.householdLabel) like :labelPattern escape '!')
              and (:reviewStatus is null or exists (
                    select r.reviewId from PlotReviewJpaEntity r
                    where r.registryEntryId = e.registryEntryId and r.geometryHash = e.geometryHash
                      and (r.areaHectares is null or r.areaHectares = e.areaHectares)
                      and r.status = :reviewStatus
                      and not exists (
                        select r2.reviewId from PlotReviewJpaEntity r2
                        where r2.registryEntryId = e.registryEntryId and r2.geometryHash = e.geometryHash
                          and (r2.areaHectares is null or r2.areaHectares = e.areaHectares)
                          and r2.reviewId <> r.reviewId
                          and (
                            (r2.status in :openStatuses and r.status not in :openStatuses)
                            or (
                              (case when r2.status in :openStatuses then 1 else 0 end)
                                = (case when r.status in :openStatuses then 1 else 0 end)
                              and (r2.openedAt > r.openedAt
                                or (r2.openedAt = r.openedAt and r2.reviewId < r.reviewId))
                            )
                          )
                      )
                  ))
            order by e.importedAt desc, e.registryEntryId asc
            """)
    List<PlotRegistryEntryJpaEntity> findMine(@Param("sellerId") String sellerId,
                                             @Param("status") GeoVerificationStatus status,
                                             @Param("risk") GeoRiskLevel risk,
                                             @Param("labelPattern") String labelPattern,
                                             @Param("reviewStatus") PlotReviewStatus reviewStatus,
                                             @Param("openStatuses") Collection<PlotReviewStatus> openStatuses,
                                             Pageable pageable);

    @Query("""
            select count(e) from PlotRegistryEntryJpaEntity e
            where e.sellerId = :sellerId and e.deletedAt is null
              and (:status is null or e.geoVerificationStatus = :status)
              and (:risk is null or e.geoRiskLevel = :risk)
              and (:labelPattern is null or lower(e.householdLabel) like :labelPattern escape '!')
              and (:reviewStatus is null or exists (
                    select r.reviewId from PlotReviewJpaEntity r
                    where r.registryEntryId = e.registryEntryId and r.geometryHash = e.geometryHash
                      and (r.areaHectares is null or r.areaHectares = e.areaHectares)
                      and r.status = :reviewStatus
                      and not exists (
                        select r2.reviewId from PlotReviewJpaEntity r2
                        where r2.registryEntryId = e.registryEntryId and r2.geometryHash = e.geometryHash
                          and (r2.areaHectares is null or r2.areaHectares = e.areaHectares)
                          and r2.reviewId <> r.reviewId
                          and (
                            (r2.status in :openStatuses and r.status not in :openStatuses)
                            or (
                              (case when r2.status in :openStatuses then 1 else 0 end)
                                = (case when r.status in :openStatuses then 1 else 0 end)
                              and (r2.openedAt > r.openedAt
                                or (r2.openedAt = r.openedAt and r2.reviewId < r.reviewId))
                            )
                          )
                      )
                  ))
            """)
    long countMine(@Param("sellerId") String sellerId, @Param("status") GeoVerificationStatus status,
                   @Param("risk") GeoRiskLevel risk, @Param("labelPattern") String labelPattern,
                   @Param("reviewStatus") PlotReviewStatus reviewStatus,
                   @Param("openStatuses") Collection<PlotReviewStatus> openStatuses);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            UPDATE PlotRegistryEntryJpaEntity p
            SET p.geoVerificationStatus = :target, p.geoCheckedAt = :at
            WHERE p.geoVerificationStatus = :expected
              AND p.geoCheckStartedAt < :cutoff
            """)
    int transitionGeoCheckStartedBefore(@Param("expected") GeoVerificationStatus expected,
                                        @Param("target") GeoVerificationStatus target,
                                        @Param("cutoff") LocalDateTime cutoff,
                                        @Param("at") LocalDateTime at);

    // never attempted first, then least recently attempted, then oldest import; a deleted plot is not checked
    @Query("""
            SELECT p FROM PlotRegistryEntryJpaEntity p
            WHERE p.geoVerificationStatus = :status
              AND p.deletedAt IS NULL
            ORDER BY p.geoCheckAttemptedAt ASC NULLS FIRST, p.importedAt ASC
            """)
    List<PlotRegistryEntryJpaEntity> findGeoCheckQueue(@Param("status") GeoVerificationStatus status, Pageable pageable);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            UPDATE PlotRegistryEntryJpaEntity p
            SET p.geoCheckAttemptedAt = :attemptedAt
            WHERE p.registryEntryId IN :registryEntryIds
              AND p.geoVerificationStatus = :expected
            """)
    int markGeoCheckAttempted(@Param("registryEntryIds") Collection<String> registryEntryIds,
                              @Param("expected") GeoVerificationStatus expected,
                              @Param("attemptedAt") LocalDateTime attemptedAt);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            UPDATE PlotRegistryEntryJpaEntity p
            SET p.geoVerificationStatus = :target, p.geoRiskLevel = :riskLevel, p.geoCheckedAt = :checkedAt
            WHERE p.registryEntryId = :registryEntryId
              AND p.geoVerificationStatus = :expected
              AND p.geometryHash = :geometryHash
              AND (:pointArea IS NULL OR p.areaHectares = :pointArea)
              AND p.deletedAt IS NULL
            """)
    int applyGeoRisk(@Param("registryEntryId") String registryEntryId,
                     @Param("geometryHash") String geometryHash,
                     @Param("pointArea") BigDecimal pointArea,
                     @Param("expected") GeoVerificationStatus expected,
                     @Param("target") GeoVerificationStatus target,
                     @Param("riskLevel") GeoRiskLevel riskLevel,
                     @Param("checkedAt") LocalDateTime checkedAt);

    // a row whose shape or declared province changed since the check, or that was deleted, keeps its own answer
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            UPDATE PlotRegistryEntryJpaEntity p
            SET p.provinceMismatch = :mismatch
            WHERE p.registryEntryId = :registryEntryId
              AND p.geometryHash = :geometryHash
              AND (:pointArea IS NULL OR p.areaHectares = :pointArea)
              AND p.declaredProvince = :declaredProvince
              AND p.deletedAt IS NULL
            """)
    int applyProvinceCheck(@Param("registryEntryId") String registryEntryId,
                           @Param("geometryHash") String geometryHash,
                           @Param("pointArea") BigDecimal pointArea,
                           @Param("declaredProvince") Province declaredProvince,
                           @Param("mismatch") boolean mismatch);

    // spatial-index pre-filter for UC12: other sellers' live plots touching a long-lat WKT shape
    @Query(value = """
            SELECT registry_entry_id FROM plot_registry_entry
            WHERE seller_id <> :sellerId
              AND deleted_at IS NULL
              AND ST_Intersects(geo_json, ST_GeomFromText(:wkt, 4326, 'axis-order=long-lat'))
            """, nativeQuery = true)
    List<String> findOtherSellersIdsIntersecting(@Param("sellerId") String sellerId, @Param("wkt") String wkt);

    @Query(value = "SELECT registry_entry_id FROM plot_registry_entry WHERE registry_entry_id = :id FOR UPDATE",
            nativeQuery = true)
    List<String> lockById(@Param("id") String registryEntryId);
}

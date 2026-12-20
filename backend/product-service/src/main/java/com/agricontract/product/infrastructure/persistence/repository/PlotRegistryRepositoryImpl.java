package com.agricontract.product.infrastructure.persistence.repository;

import com.agricontract.product.common.exception.DuplicatePlotHouseholdException;
import com.agricontract.product.domain.model.PlotRegistryEntry;
import com.agricontract.product.domain.model.vo.GeoRiskCheck;
import com.agricontract.product.domain.model.vo.GeoVerificationStatus;
import com.agricontract.product.domain.model.vo.PlotGeometry;
import com.agricontract.product.domain.model.vo.PlotReviewStatus;
import com.agricontract.product.domain.model.vo.ProvinceCheck;
import com.agricontract.product.domain.model.vo.RegistryEntryId;
import com.agricontract.product.domain.repository.PageQuery;
import com.agricontract.product.domain.repository.PlotFilter;
import com.agricontract.product.domain.repository.PlotRegistryRepository;
import com.agricontract.product.domain.service.PlotGeometries;
import com.agricontract.product.infrastructure.persistence.entity.PlotGeoRiskCheckJpaEntity;
import com.agricontract.product.infrastructure.persistence.entity.PlotProvinceCheckJpaEntity;
import com.agricontract.product.infrastructure.persistence.mapper.PlotRegistryMapper;
import lombok.RequiredArgsConstructor;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
@RequiredArgsConstructor
public class PlotRegistryRepositoryImpl implements PlotRegistryRepository {
    // V12 (D113): over live plots only, so a deleted plot frees its label
    private static final String SELLER_HOUSEHOLD_KEY = "uk_plot_registry_seller_active_household";

    private final PlotRegistryMapper plotRegistryMapper;
    private static final List<PlotReviewStatus> OPEN_REVIEW_STATUSES =
            Arrays.stream(PlotReviewStatus.values()).filter(PlotReviewStatus::isOpen).toList();

    private final PlotRegistryEntryJpaRepository plotRegistryEntryJpaRepository;
    private final PlotGeoRiskCheckJpaRepository plotGeoRiskCheckJpaRepository;
    private final PlotProvinceCheckJpaRepository plotProvinceCheckJpaRepository;

    @Override
    public Optional<PlotRegistryEntry> findBySellerIdAndHouseholdLabel(String sellerId, String householdLabel) {
        return plotRegistryEntryJpaRepository.findBySellerIdAndHouseholdLabelAndDeletedAtIsNull(sellerId,
                        householdLabel)
                .map(plotRegistryMapper::toDomain);
    }

    @Override
    public List<PlotRegistryEntry> findAllById(Collection<RegistryEntryId> registryEntryIds) {
        return plotRegistryEntryJpaRepository.findAllById(registryEntryIds.stream().map(RegistryEntryId::value).toList())
                .stream().map(plotRegistryMapper::toDomain).toList();
    }

    @Override
    public List<PlotRegistryEntry> findBySellerIdNewestFirst(String sellerId, PlotFilter filter, PageQuery page) {
        return plotRegistryEntryJpaRepository.findMine(sellerId, filter.geoVerificationStatus(),
                        filter.geoRiskLevel(), labelPattern(filter), filter.reviewStatus(), OPEN_REVIEW_STATUSES,
                        PageRequest.of(page.page(), page.size()))
                .stream().map(plotRegistryMapper::toDomain).toList();
    }

    @Override
    public long countBySellerId(String sellerId, PlotFilter filter) {
        return plotRegistryEntryJpaRepository.countMine(sellerId, filter.geoVerificationStatus(),
                filter.geoRiskLevel(), labelPattern(filter), filter.reviewStatus(), OPEN_REVIEW_STATUSES);
    }

    // "contains", case-insensitive; the seller's % and _ match themselves
    static String labelPattern(PlotFilter filter) {
        return LikePatterns.contains(filter.labelContains());
    }

    @Override
    @Transactional
    public PlotRegistryEntry create(PlotRegistryEntry entry) {
        // flush so a concurrent insert of the same (seller, household) fails here on the unique key
        try {
            return plotRegistryMapper.toDomain(
                    plotRegistryEntryJpaRepository.saveAndFlush(plotRegistryMapper.toJpaEntity(entry)));
        } catch (DataIntegrityViolationException e) {
            if (violates(e, SELLER_HOUSEHOLD_KEY)) {
                throw new DuplicatePlotHouseholdException(entry.getHouseholdLabel(), e);
            }
            throw e;
        }
    }

    // MySQL names the key as "plot_registry_entry.uk_..." since 8.0.19, bare "uk_..." before
    private static boolean violates(Throwable e, String constraint) {
        for (Throwable cause = e; cause != null; cause = cause.getCause()) {
            if (cause instanceof ConstraintViolationException violation && violation.getConstraintName() != null
                    && violation.getConstraintName().endsWith(constraint)) {
                return true;
            }
        }
        return false;
    }

    @Override
    @Transactional
    public PlotRegistryEntry update(PlotRegistryEntry entry) {
        var entity = plotRegistryEntryJpaRepository.findById(entry.getRegistryEntryId().value())
                .orElseThrow(() -> new IllegalStateException("Plot " + entry.getRegistryEntryId().value() + " not found"));
        plotRegistryMapper.copyMutable(entry, entity);
        plotRegistryEntryJpaRepository.saveAndFlush(entity);
        return entry;
    }

    @Override
    @Transactional
    public int markUnverifiedGeoCheckStartedBefore(Instant cutoff, Instant at) {
        return plotRegistryEntryJpaRepository.transitionGeoCheckStartedBefore(GeoVerificationStatus.PENDING,
                GeoVerificationStatus.UNVERIFIED, LocalDateTime.ofInstant(cutoff, ZoneOffset.UTC),
                LocalDateTime.ofInstant(at, ZoneOffset.UTC));
    }

    @Override
    public List<PlotRegistryEntry> findPendingGeoCheck(int limit) {
        return plotRegistryEntryJpaRepository.findGeoCheckQueue(GeoVerificationStatus.PENDING, PageRequest.of(0, limit))
                .stream().map(plotRegistryMapper::toDomain).toList();
    }

    @Override
    @Transactional
    public void markGeoCheckAttempted(Collection<RegistryEntryId> registryEntryIds, Instant attemptedAt) {
        if (registryEntryIds.isEmpty()) {
            return;
        }
        plotRegistryEntryJpaRepository.markGeoCheckAttempted(
                registryEntryIds.stream().map(RegistryEntryId::value).toList(), GeoVerificationStatus.PENDING,
                LocalDateTime.ofInstant(attemptedAt, ZoneOffset.UTC));
    }

    @Override
    @Transactional
    public boolean recordGeoCheck(GeoRiskCheck check) {
        int applied = plotRegistryEntryJpaRepository.applyGeoRisk(check.registryEntryId().value(),
                check.geometryHash(), check.shape().pointAreaHectares(), GeoVerificationStatus.PENDING, GeoVerificationStatus.CHECKED, check.riskLevel(),
                LocalDateTime.ofInstant(check.checkedAt(), ZoneOffset.UTC));
        if (applied == 0) {
            return false;
        }
        plotGeoRiskCheckJpaRepository.save(PlotGeoRiskCheckJpaEntity.builder()
                .registryEntryId(check.registryEntryId().value())
                .geometryHash(check.geometryHash())
                .datasetVersion(check.datasetVersion())
                .geoRiskLevel(check.riskLevel())
                .matchedBaselineAreaIds(check.matchedBaselineAreaIds())
                .checkedAt(LocalDateTime.ofInstant(check.checkedAt(), ZoneOffset.UTC))
                .build());
        return true;
    }

    @Override
    @Transactional
    public boolean recordProvinceCheck(ProvinceCheck check) {
        int applied = plotRegistryEntryJpaRepository.applyProvinceCheck(check.registryEntryId().value(),
                check.geometryHash(), check.shape().pointAreaHectares(), check.declaredProvince(), check.mismatch());
        if (applied == 0) {
            return false;
        }
        plotProvinceCheckJpaRepository.save(PlotProvinceCheckJpaEntity.builder()
                .registryEntryId(check.registryEntryId().value())
                .geometryHash(check.geometryHash())
                .datasetVersion(check.datasetVersion())
                .declaredProvince(check.declaredProvince())
                .matchedProvinces(check.matchedProvinces().stream().map(Enum::name).toList())
                .provinceMismatch(check.mismatch())
                .checkedAt(LocalDateTime.ofInstant(check.checkedAt(), ZoneOffset.UTC))
                .build());
        return true;
    }

    @Override
    public List<PlotRegistryEntry> findOtherSellersNear(String sellerId, PlotGeometry geometry) {
        List<String> ids = plotRegistryEntryJpaRepository.findOtherSellersIdsIntersecting(sellerId,
                PlotGeometries.searchEnvelopeWkt(geometry));
        if (ids.isEmpty()) {
            return List.of();
        }
        return plotRegistryEntryJpaRepository.findAllById(ids).stream().map(plotRegistryMapper::toDomain).toList();
    }

    @Override
    @Transactional
    public void lockForReview(RegistryEntryId registryEntryId) {
        if (plotRegistryEntryJpaRepository.lockById(registryEntryId.value()).isEmpty()) {
            throw new IllegalStateException("Plot " + registryEntryId.value() + " not found");
        }
    }

    @Override
    @Transactional
    public Optional<PlotRegistryEntry> lockById(RegistryEntryId registryEntryId) {
        if (plotRegistryEntryJpaRepository.lockById(registryEntryId.value()).isEmpty()) {
            return Optional.empty();
        }
        // read after the lock, so the entry is the row as the lock holder sees it
        return plotRegistryEntryJpaRepository.findById(registryEntryId.value()).map(plotRegistryMapper::toDomain);
    }
}

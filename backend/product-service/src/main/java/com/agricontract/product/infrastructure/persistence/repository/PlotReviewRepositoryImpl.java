package com.agricontract.product.infrastructure.persistence.repository;

import com.agricontract.product.common.exception.WriteConflictException;
import com.agricontract.product.domain.model.PlotReview;
import com.agricontract.product.domain.model.vo.PlotOverlap;
import com.agricontract.product.domain.model.vo.PlotReviewDecision;
import com.agricontract.product.domain.model.vo.PlotReviewId;
import com.agricontract.product.domain.model.vo.PlotReviewReason;
import com.agricontract.product.domain.model.vo.PlotReviewStatus;
import com.agricontract.product.domain.model.vo.PlotShape;
import com.agricontract.product.domain.model.vo.RegistryEntryId;
import com.agricontract.product.domain.repository.PageQuery;
import com.agricontract.product.domain.repository.PlotReviewRepository;
import com.agricontract.product.infrastructure.persistence.entity.PlotReviewDecisionJpaEntity;
import com.agricontract.product.infrastructure.persistence.entity.PlotReviewJpaEntity;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

@Repository
@RequiredArgsConstructor
public class PlotReviewRepositoryImpl implements PlotReviewRepository {

    private static final EnumSet<PlotReviewStatus> OPEN =
            EnumSet.of(PlotReviewStatus.OPEN, PlotReviewStatus.NEEDS_EVIDENCE);

    private final PlotReviewJpaRepository reviewJpaRepository;
    private final PlotReviewDecisionJpaRepository decisionJpaRepository;

    @Override
    @Transactional(readOnly = true)
    public Optional<PlotReview> findById(PlotReviewId reviewId) {
        return reviewJpaRepository.findById(reviewId.value()).map(this::toDomain);
    }

    @Override
    @Transactional
    public Optional<PlotReview> lockById(PlotReviewId reviewId) {
        return reviewJpaRepository.lockByReviewId(reviewId.value()).map(this::toDomain);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<PlotReview> findOpenFor(RegistryEntryId registryEntryId) {
        return reviewJpaRepository.findFirstByRegistryEntryIdAndStatusIn(registryEntryId.value(), OPEN)
                .map(this::toDomain);
    }

    @Override
    @Transactional(readOnly = true)
    public List<PlotReview> findByStatusOldestFirst(Collection<PlotReviewStatus> statuses, PlotReviewReason reason,
                                                    String contains, PageQuery page) {
        List<String> ids = reviewJpaRepository.findIdsByStatusOldestFirst(statuses, reason,
                LikePatterns.contains(contains), PageRequest.of(page.page(), page.size()));
        if (ids.isEmpty()) {
            return List.of();
        }
        Map<String, PlotReviewJpaEntity> byId = reviewJpaRepository.findAllById(ids).stream()
                .collect(Collectors.toMap(PlotReviewJpaEntity::getReviewId, e -> e));
        Map<String, List<PlotReviewDecision>> decisions = decisionsOf(ids);
        return ids.stream().map(byId::get)
                .map(e -> toDomain(e, decisions.getOrDefault(e.getReviewId(), List.of())))
                .toList();
    }

    @Override
    public long countByStatus(Collection<PlotReviewStatus> statuses, PlotReviewReason reason, String contains) {
        return reviewJpaRepository.countByStatus(statuses, reason, LikePatterns.contains(contains));
    }

    @Override
    @Transactional
    public PlotReview save(PlotReview review) {
        PlotReviewJpaEntity entity = reviewJpaRepository.findById(review.getReviewId().value())
                .orElseGet(() -> PlotReviewJpaEntity.builder()
                        .reviewId(review.getReviewId().value())
                        .registryEntryId(review.getRegistryEntryId().value())
                        .geometryHash(review.getShape().geometryHash())
                        .areaHectares(review.getShape().pointAreaHectares())
                        .openedAt(toUtc(review.getOpenedAt()))
                        .build());
        entity.setStatus(review.getStatus());
        entity.setReasons(new HashSet<>(review.getReasons()));
        entity.setOverlaps(review.getOverlaps().stream()
                .map(o -> new PlotReviewJpaEntity.Overlap(o.otherRegistryEntryId().value(), o.overlapPercent()))
                .collect(Collectors.toCollection(HashSet::new)));
        try {
            // flush so a second open review of the plot trips uk_plot_review_open_entry here, not at commit
            reviewJpaRepository.saveAndFlush(entity);
        } catch (DataIntegrityViolationException e) {
            throw new WriteConflictException("Plot " + review.getRegistryEntryId().value()
                    + " already has an open review", e);
        }
        return review;
    }

    @Override
    public Optional<DecisionKey> findDecisionKey(String operatorId, String idempotencyKey) {
        return decisionJpaRepository.findByOperatorIdAndIdempotencyKey(operatorId, idempotencyKey)
                .map(d -> new DecisionKey(new PlotReviewId(d.getReviewId()), d.getRequestFingerprint()));
    }

    @Override
    @Transactional
    public void recordDecision(PlotReviewId reviewId, PlotReviewDecision decision, String idempotencyKey,
                               String requestFingerprint) {
        try {
            decisionJpaRepository.saveAndFlush(PlotReviewDecisionJpaEntity.builder()
                    .reviewId(reviewId.value())
                    .decision(decision.decision())
                    .note(decision.note())
                    .operatorId(decision.operatorId())
                    .idempotencyKey(idempotencyKey)
                    .requestFingerprint(requestFingerprint)
                    .decidedAt(toUtc(decision.decidedAt()))
                    .build());
        } catch (DataIntegrityViolationException e) {
            throw new WriteConflictException("Idempotency-Key " + idempotencyKey + " was already used", e);
        }
    }

    @Override
    @Transactional(readOnly = true)
    public Map<PlotOnShape, PlotReview> findLatestOn(Collection<PlotOnShape> shapes) {
        if (shapes.isEmpty()) {
            return Map.of();
        }
        Set<PlotOnShape> wanted = new HashSet<>(shapes);
        List<PlotReviewJpaEntity> rows = reviewJpaRepository.findByRegistryEntryIdIn(
                shapes.stream().map(s -> s.registryEntryId().value()).distinct().toList());
        // the open review wins, then the most recently opened one
        Comparator<PlotReviewJpaEntity> latestFirst = Comparator
                .comparing((PlotReviewJpaEntity r) -> !OPEN.contains(r.getStatus()))
                .thenComparing(PlotReviewJpaEntity::getOpenedAt, Comparator.reverseOrder())
                .thenComparing(PlotReviewJpaEntity::getReviewId);
        Map<PlotOnShape, PlotReviewJpaEntity> latest = new HashMap<>();
        rows.stream().sorted(latestFirst).forEach(r -> {
            PlotOnShape key = new PlotOnShape(new RegistryEntryId(r.getRegistryEntryId()), shapeOf(r));
            if (wanted.contains(key)) {
                latest.putIfAbsent(key, r);
            }
        });
        if (latest.isEmpty()) {
            return Map.of();
        }
        Map<String, List<PlotReviewDecision>> decisions = decisionsOf(
                latest.values().stream().map(PlotReviewJpaEntity::getReviewId).toList());
        Map<PlotOnShape, PlotReview> result = new HashMap<>();
        latest.forEach((key, row) -> result.put(key,
                toDomain(row, decisions.getOrDefault(row.getReviewId(), List.of()))));
        return result;
    }

    private static PlotShape shapeOf(PlotReviewJpaEntity entity) {
        return new PlotShape(entity.getGeometryHash(), entity.getAreaHectares());
    }

    private PlotReview toDomain(PlotReviewJpaEntity entity) {
        return toDomain(entity, decisionsOf(List.of(entity.getReviewId())).getOrDefault(entity.getReviewId(),
                List.of()));
    }

    private static PlotReview toDomain(PlotReviewJpaEntity entity, List<PlotReviewDecision> decisions) {
        return PlotReview.reconstruct(
                new PlotReviewId(entity.getReviewId()),
                new RegistryEntryId(entity.getRegistryEntryId()),
                entity.getStatus(),
                shapeOf(entity),
                entity.getReasons(),
                entity.getOverlaps().stream()
                        .map(o -> new PlotOverlap(new RegistryEntryId(o.getOtherRegistryEntryId()),
                                o.getOverlapPercent()))
                        .toList(),
                decisions,
                entity.getOpenedAt().toInstant(ZoneOffset.UTC),
                entity.getVersion());
    }

    private Map<String, List<PlotReviewDecision>> decisionsOf(Collection<String> reviewIds) {
        return decisionJpaRepository.findByReviewIdInOrderByDecidedAtAscDecisionIdAsc(reviewIds).stream()
                .collect(Collectors.groupingBy(PlotReviewDecisionJpaEntity::getReviewId,
                        Collectors.mapping(d -> new PlotReviewDecision(d.getDecision(), d.getNote(),
                                d.getOperatorId(), d.getDecidedAt().toInstant(ZoneOffset.UTC)),
                                Collectors.toList())));
    }

    private static LocalDateTime toUtc(Instant instant) {
        return LocalDateTime.ofInstant(instant, ZoneOffset.UTC);
    }
}

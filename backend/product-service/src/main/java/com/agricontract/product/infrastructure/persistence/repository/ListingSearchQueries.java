package com.agricontract.product.infrastructure.persistence.repository;

import com.agricontract.product.domain.model.vo.CoffeeType;
import com.agricontract.product.domain.model.vo.GeoRiskLevel;
import com.agricontract.product.domain.model.vo.ListingStatus;
import com.agricontract.product.domain.model.vo.Province;
import com.agricontract.product.domain.repository.ListingFacets;
import com.agricontract.product.domain.repository.ListingFacets.Count;
import com.agricontract.product.domain.repository.ListingSearchFilter;
import com.agricontract.product.domain.repository.MatchCandidateFilter;
import com.agricontract.product.infrastructure.persistence.entity.ListingJpaEntity;
import com.agricontract.product.infrastructure.persistence.entity.ListingPlotJpaEntity;
import com.agricontract.product.infrastructure.persistence.entity.PlotRegistryEntryJpaEntity;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Tuple;
import jakarta.persistence.criteria.AbstractQuery;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Order;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import lombok.RequiredArgsConstructor;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * searchListings in the database (#901): the filters, the sort with listingId as tie-break so paging is stable, and
 * the facets over the same search. Only listings a buyer can reserve from now: AVAILABLE or PARTIALLY_COMMITTED and
 * not suspended (D158). RFQ match candidates (design §8d) are read from the same open listings.
 */
@RequiredArgsConstructor
class ListingSearchQueries {

    private static final List<ListingStatus> OPEN =
            List.of(ListingStatus.AVAILABLE, ListingStatus.PARTIALLY_COMMITTED);

    private final EntityManager entityManager;

    List<ListingJpaEntity> search(ListingSearchFilter filter, int page, int size) {
        CriteriaBuilder cb = entityManager.getCriteriaBuilder();
        CriteriaQuery<ListingJpaEntity> query = cb.createQuery(ListingJpaEntity.class);
        Root<ListingJpaEntity> l = query.from(ListingJpaEntity.class);
        query.select(l).where(where(cb, query, l, filter)).orderBy(order(cb, l, filter.sort()));
        return entityManager.createQuery(query).setFirstResult(page * size).setMaxResults(size).getResultList();
    }

    long count(ListingSearchFilter filter) {
        CriteriaBuilder cb = entityManager.getCriteriaBuilder();
        CriteriaQuery<Long> query = cb.createQuery(Long.class);
        Root<ListingJpaEntity> l = query.from(ListingJpaEntity.class);
        query.select(cb.count(l)).where(where(cb, query, l, filter));
        return entityManager.createQuery(query).getSingleResult();
    }

    ListingFacets facets(ListingSearchFilter filter) {
        CriteriaBuilder cb = entityManager.getCriteriaBuilder();

        CriteriaQuery<Tuple> prices = cb.createTupleQuery();
        Root<ListingJpaEntity> l = prices.from(ListingJpaEntity.class);
        prices.multiselect(cb.min(l.<BigDecimal>get("askingUnitPrice")), cb.max(l.<BigDecimal>get("askingUnitPrice")))
                .where(where(cb, prices, l, filter));
        Tuple range = entityManager.createQuery(prices).getSingleResult();

        CriteriaQuery<Tuple> types = cb.createTupleQuery();
        Root<ListingJpaEntity> t = types.from(ListingJpaEntity.class);
        Expression<CoffeeType> type = t.get("qualityType");
        types.multiselect(type, cb.count(t))
                .where(cb.and(where(cb, types, t, filter)), cb.isNotNull(type))
                .groupBy(type);
        List<Count<CoffeeType>> coffeeTypes = entityManager.createQuery(types).getResultList().stream()
                .map(row -> new Count<>(row.get(0, CoffeeType.class), row.get(1, Long.class)))
                .sorted(byCount())
                .toList();

        // a listing counts once per province its plots declare
        CriteriaQuery<Tuple> provinces = cb.createTupleQuery();
        Root<ListingJpaEntity> pl = provinces.from(ListingJpaEntity.class);
        Root<ListingPlotJpaEntity> copy = provinces.from(ListingPlotJpaEntity.class);
        Root<PlotRegistryEntryJpaEntity> plot = provinces.from(PlotRegistryEntryJpaEntity.class);
        Expression<Province> province = plot.get("declaredProvince");
        provinces.multiselect(province, cb.countDistinct(pl.get("listingId")))
                .where(cb.and(where(cb, provinces, pl, filter)),
                        cb.equal(copy.get("listingId"), pl.get("listingId")),
                        cb.equal(plot.get("registryEntryId"), copy.get("sourceRegistryEntryId")))
                .groupBy(province);
        List<Count<Province>> byProvince = entityManager.createQuery(provinces).getResultList().stream()
                .map(row -> new Count<>(row.get(0, Province.class), row.get(1, Long.class)))
                .sorted(byCount())
                .toList();

        return new ListingFacets(byProvince, coffeeTypes, range.get(0, BigDecimal.class),
                range.get(1, BigDecimal.class));
    }

    List<ListingJpaEntity> matchCandidates(MatchCandidateFilter filter, int offset, int limit) {
        CriteriaBuilder cb = entityManager.getCriteriaBuilder();
        CriteriaQuery<ListingJpaEntity> query = cb.createQuery(ListingJpaEntity.class);
        Root<ListingJpaEntity> l = query.from(ListingJpaEntity.class);
        List<Predicate> where = new ArrayList<>(List.of(
                l.get("status").in(OPEN),
                cb.isNull(l.get("suspendedAt")),
                cb.equal(l.get("qualityType"), filter.coffeeType()),
                // a NULL counter is sold out and a NULL minimum is a legacy row: neither comparison holds for NULL
                cb.greaterThan(l.get("quantityAvailable"), BigDecimal.ZERO),
                cb.lessThanOrEqualTo(l.get("minOrderQuantity"), filter.quantityKg()),
                cb.isNotNull(l.get("sellerOrganizationId"))));
        if (filter.listingIds() != null) {
            where.add(l.get("listingId").in(filter.listingIds()));
        }
        if (filter.requireEudrPass()) {
            // the same rule as EudrStatus.ofPlot; a listing without plots does not pass
            where.add(cb.exists(plotsOf(cb, query, l, (plot, sub) -> cb.conjunction())));
            where.add(cb.not(cb.exists(plotsOf(cb, query, l, (plot, sub) -> notLowRisk(cb, plot)))));
        }
        query.select(l).where(where.toArray(Predicate[]::new)).orderBy(cb.asc(l.get("listingId")));
        return entityManager.createQuery(query).setFirstResult(offset).setMaxResults(limit).getResultList();
    }

    // an unchecked plot (level null) counts
    private static Predicate notLowRisk(CriteriaBuilder cb, Root<PlotRegistryEntryJpaEntity> plot) {
        return cb.or(cb.isNull(plot.get("geoRiskLevel")),
                cb.notEqual(plot.get("geoRiskLevel"), GeoRiskLevel.LOW_RISK));
    }

    private static <T extends Enum<T>> Comparator<Count<T>> byCount() {
        return Comparator.<Count<T>>comparingLong(c -> -c.count()).thenComparing(c -> c.value().name());
    }

    private static Predicate[] where(CriteriaBuilder cb, AbstractQuery<?> query, Root<ListingJpaEntity> l,
                                     ListingSearchFilter filter) {
        List<Predicate> where = new ArrayList<>();
        where.add(l.get("status").in(OPEN));
        where.add(cb.isNull(l.get("suspendedAt")));
        String pattern = LikePatterns.contains(filter.contains());
        if (pattern != null) {
            where.add(cb.or(cb.like(cb.lower(l.get("productName")), pattern, '!'),
                    cb.like(cb.lower(l.get("regionText")), pattern, '!'),
                    cb.like(cb.lower(l.get("sellerOrgName")), pattern, '!')));
        }
        if (filter.province() != null) {
            Subquery<String> declared = plotsOf(cb, query, l, (plot, sub) ->
                    cb.equal(plot.get("declaredProvince"), filter.province()));
            where.add(cb.exists(declared));
        }
        if (filter.coffeeType() != null) {
            where.add(cb.equal(l.get("qualityType"), filter.coffeeType()));
        }
        if (filter.minPrice() != null) {
            where.add(cb.greaterThanOrEqualTo(l.get("askingUnitPrice"), filter.minPrice()));
        }
        if (filter.maxPrice() != null) {
            where.add(cb.lessThanOrEqualTo(l.get("askingUnitPrice"), filter.maxPrice()));
        }
        if (filter.minQuantityKg() != null) {
            where.add(cb.greaterThanOrEqualTo(l.get("quantityAvailable"), filter.minQuantityKg()));
        }
        if (filter.availableBy() != null) {
            where.add(cb.or(cb.isNull(l.get("estimatedAvailabilityDate")),
                    cb.lessThanOrEqualTo(l.get("estimatedAvailabilityDate"), filter.availableBy())));
        }
        if (filter.verifiedPlotsOnly()) {
            where.add(cb.exists(plotsOf(cb, query, l, (plot, sub) -> cb.conjunction())));
            // a plot that is neither LOW_RISK nor verified by field photo
            where.add(cb.not(cb.exists(plotsOf(cb, query, l, (plot, sub) -> cb.and(
                    notLowRisk(cb, plot),
                    cb.isNull(plot.get("fieldPhotoVerifiedAt")))))));
        }
        if (filter.sellerId() != null) {
            where.add(cb.equal(l.get("sellerId"), filter.sellerId()));
        }
        if (filter.sellerOrganizationId() != null) {
            where.add(cb.equal(l.get("sellerOrganizationId"), filter.sellerOrganizationId()));
        }
        return where.toArray(Predicate[]::new);
    }

    private interface PlotCondition {
        Predicate on(Root<PlotRegistryEntryJpaEntity> plot, Subquery<String> sub);
    }

    // the registry plots the listing's copies come from, with one more condition on the plot
    private static Subquery<String> plotsOf(CriteriaBuilder cb, AbstractQuery<?> query, Root<ListingJpaEntity> l,
                                            PlotCondition condition) {
        Subquery<String> sub = query.subquery(String.class);
        Root<ListingPlotJpaEntity> copy = sub.from(ListingPlotJpaEntity.class);
        Root<PlotRegistryEntryJpaEntity> plot = sub.from(PlotRegistryEntryJpaEntity.class);
        return sub.select(copy.get("sourceRegistryEntryId")).where(
                cb.equal(copy.get("listingId"), l.get("listingId")),
                cb.equal(plot.get("registryEntryId"), copy.get("sourceRegistryEntryId")),
                condition.on(plot, sub));
    }

    private static List<Order> order(CriteriaBuilder cb, Root<ListingJpaEntity> l, ListingSearchFilter.Sort sort) {
        return switch (sort) {
            case NEWEST -> List.of(cb.desc(l.get("createdAt")), cb.asc(l.get("listingId")));
            case PRICE_ASC -> List.of(cb.asc(l.get("askingUnitPrice")), cb.asc(l.get("listingId")));
            case PRICE_DESC -> List.of(cb.desc(l.get("askingUnitPrice")), cb.asc(l.get("listingId")));
        };
    }
}

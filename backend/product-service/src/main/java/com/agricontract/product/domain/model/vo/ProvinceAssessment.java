package com.agricontract.product.domain.model.vo;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * Provinces of the active boundary dataset that one plot geometry intersects (design §2.2.2). Only built when at
 * least one boundary answers, so "no data" is never taken for "another province". A plot on a provincial border
 * intersects several; it matches when the declared province is one of them.
 */
public record ProvinceAssessment(String datasetVersion, Set<Province> matchedProvinces) {

    public ProvinceAssessment {
        if (datasetVersion == null || datasetVersion.isBlank()) {
            throw new IllegalArgumentException("datasetVersion must not be blank");
        }
        if (matchedProvinces == null || matchedProvinces.isEmpty()) {
            throw new IllegalArgumentException("matchedProvinces must not be empty");
        }
        matchedProvinces = Set.copyOf(EnumSet.copyOf(matchedProvinces));
    }

    public boolean mismatches(Province declaredProvince) {
        return !matchedProvinces.contains(declaredProvince);
    }

    /** Stable order for the audit record. */
    public List<Province> sortedProvinces() {
        return EnumSet.copyOf(matchedProvinces).stream().toList();
    }
}

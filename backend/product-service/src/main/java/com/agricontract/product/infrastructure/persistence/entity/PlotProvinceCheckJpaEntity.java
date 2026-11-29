package com.agricontract.product.infrastructure.persistence.entity;

import com.agricontract.product.domain.model.vo.Province;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDateTime;
import java.util.List;

// Append-only: inserted once per applied province cross-check, never updated or deleted.
@Entity
@Table(name = "plot_province_check")
@Getter @Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PlotProvinceCheckJpaEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "check_id")
    private Long checkId;

    @Column(name = "registry_entry_id", nullable = false, updatable = false, length = 255)
    private String registryEntryId;

    @Column(name = "geometry_hash", nullable = false, updatable = false, length = 64, columnDefinition = "char(64)")
    private String geometryHash;

    @Column(name = "dataset_version", nullable = false, updatable = false, length = 100)
    private String datasetVersion;

    @Enumerated(EnumType.STRING)
    @Column(name = "declared_province", nullable = false, updatable = false, length = 50)
    private Province declaredProvince;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "matched_provinces", nullable = false, updatable = false, columnDefinition = "json")
    private List<String> matchedProvinces;

    @Column(name = "province_mismatch", nullable = false, updatable = false)
    private boolean provinceMismatch;

    // UTC
    @Column(name = "checked_at", nullable = false, updatable = false)
    private LocalDateTime checkedAt;
}

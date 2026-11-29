package com.agricontract.product.infrastructure.persistence.repository;

import com.agricontract.product.infrastructure.persistence.entity.PlotProvinceCheckJpaEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface PlotProvinceCheckJpaRepository extends JpaRepository<PlotProvinceCheckJpaEntity, Long> {

    List<PlotProvinceCheckJpaEntity> findByRegistryEntryIdOrderByCheckedAtAsc(String registryEntryId);
}

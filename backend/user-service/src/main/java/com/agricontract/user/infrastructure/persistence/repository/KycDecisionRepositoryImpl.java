package com.agricontract.user.infrastructure.persistence.repository;

import com.agricontract.user.domain.model.KycDecision;
import com.agricontract.user.domain.repository.KycDecisionRepository;
import com.agricontract.user.infrastructure.persistence.entity.KycDecisionJpaEntity;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Repository
@RequiredArgsConstructor
public class KycDecisionRepositoryImpl implements KycDecisionRepository {

    private final KycDecisionJpaRepository jpaRepository;

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void append(KycDecision d) {
        jpaRepository.saveAndFlush(new KycDecisionJpaEntity(null, d.userId(), d.decision(), d.actorId(), d.reason(),
                d.decidedAt()));
    }

    @Override
    public List<KycDecision> findByUser(String userId) {
        return jpaRepository.findByUserIdOrderByDecidedAtDescIdDesc(userId).stream()
                .map(e -> new KycDecision(e.getUserId(), e.getDecision(), e.getActorId(), e.getReason(),
                        e.getDecidedAt()))
                .toList();
    }
}

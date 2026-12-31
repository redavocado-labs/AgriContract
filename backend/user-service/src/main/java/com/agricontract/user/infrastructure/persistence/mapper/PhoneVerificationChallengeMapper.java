package com.agricontract.user.infrastructure.persistence.mapper;

import com.agricontract.user.domain.model.PhoneVerificationChallenge;
import com.agricontract.user.infrastructure.persistence.entity.PhoneVerificationChallengeJpaEntity;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface PhoneVerificationChallengeMapper {

    PhoneVerificationChallengeJpaEntity toJpaEntity(PhoneVerificationChallenge domain);

    default PhoneVerificationChallenge toDomain(PhoneVerificationChallengeJpaEntity entity) {
        return new PhoneVerificationChallenge(entity.getUserId(), entity.getPhone(), entity.getCodeHash(),
                entity.getSentAt(), entity.getExpiresAt(), entity.getAttemptsLeft(), entity.getVerifiedAt());
    }
}

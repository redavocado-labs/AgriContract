package com.agricontract.user.infrastructure.persistence.repository;

import com.agricontract.user.common.exception.UserAlreadyExistsException;
import com.agricontract.user.domain.exception.ConcurrentProfileUpdateException;
import com.agricontract.user.domain.exception.EmailAlreadyClaimedException;
import com.agricontract.user.domain.model.UserProfile;
import com.agricontract.user.domain.model.vo.Role;
import com.agricontract.user.domain.model.vo.UserId;
import com.agricontract.user.domain.model.vo.VerificationStatus;
import com.agricontract.user.domain.repository.UserProfileRepository;
import com.agricontract.user.infrastructure.persistence.entity.UserProfileJpaEntity;
import com.agricontract.user.infrastructure.persistence.mapper.UserProfileMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Optional;

@Repository
@RequiredArgsConstructor
public class UserProfileRepositoryImpl implements UserProfileRepository {

    private final UserProfileJpaRepository jpaRepository;
    private final UserProfileMapper mapper;

    @Override
    public List<UserProfile> findEligibleInspectors(Instant now) {
        return jpaRepository.findEligibleInspectors(now).stream().map(mapper::toDomain).toList();
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public List<UserProfile> findAdminsForUpdate() {
        try {
            return jpaRepository.findAdminsForUpdate().stream().map(mapper::toDomain).toList();
        } catch (OptimisticLockingFailureException e) {
            // Loaded earlier in this transaction, changed by another one before the lock was granted.
            throw new ConcurrentProfileUpdateException("ADMIN accounts");
        }
    }

    @Override
    public List<UserProfile> findUnlockedByRole(Role role) {
        return jpaRepository.findByRoleAndStaffLockedAtIsNullOrderByUserId(role).stream()
                .map(mapper::toDomain).toList();
    }

    @Override
    public List<UserProfile> findInspectorLicencesExpiring(Instant after, Instant until) {
        return jpaRepository.findInspectorLicencesExpiring(after, until).stream().map(mapper::toDomain).toList();
    }

    @Override
    public boolean existsByEmail(String email) {
        return jpaRepository.existsByEmailOrVerifiedEmail(email, email);
    }

    @Override
    public PageSlice<UserProfile> search(String nameContains, Role role, int page, int size) {
        String pattern = nameContains == null ? null : "%" + escapeLike(nameContains) + "%";
        PageRequest byName = PageRequest.of(page, size, Sort.by("organizationName", "userId"));
        Page<UserProfileJpaEntity> found = jpaRepository.search(pattern, role, byName);
        return new PageSlice<>(found.getContent().stream().map(mapper::toDomain).toList(), found.getTotalElements());
    }

    // The caller's text is matched literally: % and _ are not wildcards.
    private static String escapeLike(String text) {
        return text.replace("!", "!!").replace("%", "!%").replace("_", "!_");
    }

    @Override
    @Transactional
    public UserProfile save(UserProfile userProfile) {
        try {
            UserProfileJpaEntity entity = mapper.toJpaEntity(userProfile);
            UserProfileJpaEntity savedEntity = jpaRepository.saveAndFlush(entity);
            return mapper.toDomain(savedEntity);
        } catch (DataIntegrityViolationException e) {
            throw new UserAlreadyExistsException(userProfile.getUserId().value());
        }
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public UserProfile update(UserProfile userProfile) {
        String userId = userProfile.getUserId().value();
        // Same transaction as the caller's load, so this returns the managed entity with the version read then.
        UserProfileJpaEntity entity = jpaRepository.findByUserId(userId)
                .orElseThrow(() -> new NoSuchElementException("User not found: " + userId));
        mapper.updateEntity(userProfile, entity);
        try {
            return mapper.toDomain(jpaRepository.saveAndFlush(entity));
        } catch (OptimisticLockingFailureException e) {
            throw new ConcurrentProfileUpdateException(userId);
        } catch (DataIntegrityViolationException e) {
            // The only unique key an update can break is uk_user_profiles_verified_email: someone proved it first.
            throw new EmailAlreadyClaimedException();
        }
    }

    @Override
    public Optional<UserProfile> findById(UserId userId) {
        Optional<UserProfileJpaEntity> userProfileJpaEntity = jpaRepository.findByUserId(userId.value());
        return userProfileJpaEntity.map(mapper::toDomain);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<UserProfile> findByIdForUpdate(UserId userId) {
        try {
            return jpaRepository.findByUserIdForUpdate(userId.value()).map(mapper::toDomain);
        } catch (OptimisticLockingFailureException e) {
            // Loaded earlier in this transaction, changed by another one before the lock was granted.
            throw new ConcurrentProfileUpdateException(userId.value());
        }
    }

    @Override
    public boolean existsById(UserId userId) {
        return jpaRepository.existsByUserId(userId.value());
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void bumpVersion(UserId userId) {
        jpaRepository.bumpVersion(userId.value());
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void deleteById(UserId userId) {
        jpaRepository.deleteByUserId(userId.value());
    }

    @Override
    public boolean isEmailVerifiedByAnotherUser(String email, UserId userId) {
        return jpaRepository.existsByVerifiedEmailAndUserIdNot(email, userId.value());
    }

    @Override
    public List<UserProfile> findByVerificationStatus(VerificationStatus status, int page, int size) {
        // Queue order is fixed here, never taken from the client, so it cannot reference arbitrary columns.
        PageRequest oldestFirst = PageRequest.of(page, size, Sort.by(Sort.Direction.ASC, "createdAt", "id"));
        return jpaRepository.findEmailVerifiedByVerificationStatus(status, oldestFirst).stream()
                .map(mapper::toDomain)
                .toList();
    }

    @Override
    public long countByVerificationStatus(VerificationStatus status) {
        return jpaRepository.countEmailVerifiedByVerificationStatus(status);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean applyLock(UserId userId, Instant lockedUntil, long lockRevision) {
        return jpaRepository.applyLock(userId.value(), lockedUntil, lockRevision) == 1;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean applyUnlock(UserId userId, Instant effectiveLockedUntil, long lockRevision) {
        return jpaRepository.applyUnlock(userId.value(), effectiveLockedUntil, lockRevision) == 1;
    }
}

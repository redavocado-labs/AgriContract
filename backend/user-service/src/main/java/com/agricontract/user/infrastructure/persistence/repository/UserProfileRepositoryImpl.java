package com.agricontract.user.infrastructure.persistence.repository;

import java.util.Map;
import java.util.EnumMap;
import java.util.Collection;
import com.agricontract.user.common.exception.UserAlreadyExistsException;
import com.agricontract.user.domain.exception.ConcurrentProfileUpdateException;
import com.agricontract.user.domain.exception.EmailAlreadyClaimedException;
import com.agricontract.user.domain.exception.PhoneAlreadyClaimedException;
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

    static final String VERIFIED_PHONE_KEY = "uk_user_profiles_verified_phone";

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
        String pattern = containing(nameContains);
        PageRequest byName = PageRequest.of(page, size, Sort.by("organizationName", "userId"));
        Page<UserProfileJpaEntity> found = jpaRepository.search(pattern, role, byName);
        return new PageSlice<>(found.getContent().stream().map(mapper::toDomain).toList(), found.getTotalElements());
    }

    private static String containing(String text) {
        return text == null ? null : "%" + escapeLike(text) + "%";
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
            if (violates(e, VERIFIED_PHONE_KEY)) {
                throw new PhoneAlreadyClaimedException();
            }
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
            // The unique keys an update can break are the proven email and the proven phone: someone proved it first.
            if (violates(e, VERIFIED_PHONE_KEY)) {
                throw new PhoneAlreadyClaimedException();
            }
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
    public Optional<String> findTraderIdByVerifiedPhone(String phone) {
        return jpaRepository.findTraderIdByVerifiedPhone(phone);
    }

    @Override
    public Optional<String> findTraderIdByVerifiedEmail(String email) {
        return jpaRepository.findTraderIdByVerifiedEmail(email);
    }

    @Override
    public boolean isPhoneVerifiedByAnotherUser(String phone, UserId userId) {
        return jpaRepository.existsByVerifiedPhoneAndUserIdNot(phone, userId.value());
    }

    // MySQL names the broken key in the message ("Duplicate entry ... for key 'user_profiles.uk_...'").
    private static boolean violates(DataIntegrityViolationException e, String constraint) {
        Throwable cause = e.getMostSpecificCause();
        String message = cause.getMessage();
        return message != null && message.toLowerCase(java.util.Locale.ROOT).contains(constraint);
    }

    @Override
    public boolean isEmailVerifiedByAnotherUser(String email, UserId userId) {
        return jpaRepository.existsByVerifiedEmailAndUserIdNot(email, userId.value());
    }

    @Override
    public List<UserProfile> findKycQueue(VerificationStatus status, KycQueueFilter filter, boolean newestFirst,
                                          int page, int size) {
        Sort.Direction direction = newestFirst ? Sort.Direction.DESC : Sort.Direction.ASC;
        return jpaRepository.findKycQueue(status, containing(filter.nameContains()), filter.role(),
                        PageRequest.of(page, size, Sort.by(direction, "kycSubmittedAt", "id"))).stream()
                .map(mapper::toDomain)
                .toList();
    }

    @Override
    public Map<VerificationStatus, Long> countKycQueue(KycQueueFilter filter) {
        Map<VerificationStatus, Long> counts = new EnumMap<>(VerificationStatus.class);
        for (VerificationStatus status : VerificationStatus.values()) {
            counts.put(status, 0L);
        }
        jpaRepository.countKycQueue(containing(filter.nameContains()), filter.role())
                .forEach(row -> counts.put(row.getStatus(), row.getTotal()));
        return counts;
    }

    @Override
    public List<UserProfile> findAllById(Collection<String> userIds) {
        return userIds.isEmpty() ? List.of()
                : jpaRepository.findByUserIdIn(userIds).stream().map(mapper::toDomain).toList();
    }

    @Override
    public List<UserProfile> findSharingPhoneOrTaxCode(UserProfile profile, int limit) {
        String phone = profile.comparablePhone();
        String taxCode = profile.getDetails().taxCode();
        if (phone == null && taxCode == null) {
            return List.of();
        }
        return jpaRepository.findSharing(profile.getUserId().value(), taxCode, phone, limit).stream()
                .map(mapper::toDomain).toList();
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

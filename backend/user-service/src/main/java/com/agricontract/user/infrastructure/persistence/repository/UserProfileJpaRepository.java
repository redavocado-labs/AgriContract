package com.agricontract.user.infrastructure.persistence.repository;

import java.util.Collection;
import com.agricontract.user.infrastructure.persistence.entity.UserProfileJpaEntity;
import com.agricontract.user.domain.model.vo.Role;
import com.agricontract.user.domain.model.vo.VerificationStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface UserProfileJpaRepository extends JpaRepository<UserProfileJpaEntity, Long> {
    // A locked staff account leaves the pool at once, and an INSPECTOR joins it only once OPERATOR has entered the
    // licence expiry (design §13, D141); a recorded null expiry is a licence with no expiry.
    @Query("""
            select u from UserProfileJpaEntity u
            where u.role = com.agricontract.user.domain.model.vo.Role.INSPECTOR
              and u.verificationStatus = com.agricontract.user.domain.model.vo.VerificationStatus.VERIFIED
              and (u.authorizationExpiresAt is null or u.authorizationExpiresAt > :now)
              and u.staffLockedAt is null
              and u.inspectorLicenceRecordedAt is not null
            order by u.userId
            """)
    List<UserProfileJpaEntity> findEligibleInspectors(@Param("now") Instant now);

    @Query("""
            select u from UserProfileJpaEntity u
            where u.role = com.agricontract.user.domain.model.vo.Role.INSPECTOR
              and u.staffLockedAt is null
              and u.inspectorLicenceRecordedAt is not null
              and u.authorizationExpiresAt > :after
              and u.authorizationExpiresAt <= :until
            order by u.userId
            """)
    List<UserProfileJpaEntity> findInspectorLicencesExpiring(@Param("after") Instant after,
                                                            @Param("until") Instant until);

    // Every ADMIN row, locked in id order so two ADMINs locking each other wait instead of deadlocking.
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select u from UserProfileJpaEntity u
            where u.role = com.agricontract.user.domain.model.vo.Role.ADMIN
            order by u.id
            """)
    List<UserProfileJpaEntity> findAdminsForUpdate();

    List<UserProfileJpaEntity> findByRoleAndStaffLockedAtIsNullOrderByUserId(Role role);

    // The column collation is case-insensitive, so this matches the address in any case.
    boolean existsByEmailOrVerifiedEmail(String email, String verifiedEmail);

    // q is a LIKE pattern already escaped with '!'; null means no name filter.
    @Query(value = """
            select u from UserProfileJpaEntity u
            where (:role is null or u.role = :role)
              and (:pattern is null or u.organizationName like :pattern escape '!')
            """, countQuery = """
            select count(u) from UserProfileJpaEntity u
            where (:role is null or u.role = :role)
              and (:pattern is null or u.organizationName like :pattern escape '!')
            """)
    Page<UserProfileJpaEntity> search(@Param("pattern") String pattern, @Param("role") Role role, Pageable pageable);
    Optional<UserProfileJpaEntity> findByUserId(String userId);

    // SELECT ... FOR UPDATE on uk_user_profiles_user_id: a record lock on the user's row, and a locking read returns
    // the latest committed row rather than the transaction's snapshot.
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from UserProfileJpaEntity u where u.userId = :userId")
    Optional<UserProfileJpaEntity> findByUserIdForUpdate(@Param("userId") String userId);

    boolean existsByUserId(String userId);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update UserProfileJpaEntity u set u.version = u.version + 1 where u.userId = :userId")
    int bumpVersion(@Param("userId") String userId);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from UserProfileJpaEntity u where u.userId = :userId")
    int deleteByUserId(@Param("userId") String userId);

    boolean existsByVerifiedEmailAndUserIdNot(String verifiedEmail, String userId);

    @Query("""
            select u.userId from UserProfileJpaEntity u
            where u.verifiedPhone = :phone
              and u.role in (com.agricontract.user.domain.model.vo.Role.BUYER,
                             com.agricontract.user.domain.model.vo.Role.SELLER)
            """)
    Optional<String> findTraderIdByVerifiedPhone(@Param("phone") String phone);

    @Query("""
            select u.userId from UserProfileJpaEntity u
            where u.verifiedEmail = :email
              and u.role in (com.agricontract.user.domain.model.vo.Role.BUYER,
                             com.agricontract.user.domain.model.vo.Role.SELLER)
            """)
    Optional<String> findTraderIdByVerifiedEmail(@Param("email") String email);

    boolean existsByVerifiedPhoneAndUserIdNot(String verifiedPhone, String userId);

    // D45: the KYC queue lists only profiles whose proven address is still the contact address, the same rule as
    // UserProfile.isEmailVerified() (case-insensitive, like the unique key on verified_email).
    // pattern as in search.
    @Query("""
            select u from UserProfileJpaEntity u
            where u.verificationStatus = :status
              and u.verifiedEmail is not null and lower(u.verifiedEmail) = lower(u.email)
              and (:role is null or u.role = :role)
              and (:pattern is null or u.organizationName like :pattern escape '!')
            """)
    List<UserProfileJpaEntity> findKycQueue(@Param("status") VerificationStatus status,
                                            @Param("pattern") String pattern, @Param("role") Role role,
                                            Pageable pageable);

    interface StatusCount {
        VerificationStatus getStatus();

        long getTotal();
    }

    @Query("""
            select u.verificationStatus as status, count(u) as total from UserProfileJpaEntity u
            where u.verifiedEmail is not null and lower(u.verifiedEmail) = lower(u.email)
              and (:role is null or u.role = :role)
              and (:pattern is null or u.organizationName like :pattern escape '!')
            group by u.verificationStatus
            """)
    List<StatusCount> countKycQueue(@Param("pattern") String pattern, @Param("role") Role role);

    List<UserProfileJpaEntity> findByUserIdIn(Collection<String> userIds);

    // Phones are free text, so they compare by their digits, with +84 read as 0: phoneDigits is already in that form.
    // Reads every profile; it runs only when an OPERATOR opens one KYC profile.
    @Query(value = """
            SELECT * FROM user_profiles
             WHERE user_id <> :userId AND role IN ('BUYER', 'SELLER')
               AND (tax_code = :taxCode
                    OR REGEXP_REPLACE(REGEXP_REPLACE(phone, '[^0-9]', ''), '^84', '0') = :phoneDigits)
             ORDER BY id LIMIT :max
            """, nativeQuery = true)
    List<UserProfileJpaEntity> findSharing(@Param("userId") String userId, @Param("taxCode") String taxCode,
                                           @Param("phoneDigits") String phoneDigits, @Param("max") int max);

    // Native because locked_until is not updatable through the entity and last_lock_revision is not mapped at all:
    // only these two statements write them.
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
            UPDATE user_profiles
               SET locked_until = :lockedUntil,
                   last_lock_revision = :lockRevision
             WHERE user_id = :userId AND last_lock_revision < :lockRevision
            """, nativeQuery = true)
    int applyLock(@Param("userId") String userId, @Param("lockedUntil") Instant lockedUntil,
                  @Param("lockRevision") long lockRevision);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
            UPDATE user_profiles
               SET locked_until = :effectiveLockedUntil,
                   last_lock_revision = :lockRevision
             WHERE user_id = :userId AND last_lock_revision < :lockRevision
            """, nativeQuery = true)
    int applyUnlock(@Param("userId") String userId, @Param("effectiveLockedUntil") Instant effectiveLockedUntil,
                    @Param("lockRevision") long lockRevision);
}

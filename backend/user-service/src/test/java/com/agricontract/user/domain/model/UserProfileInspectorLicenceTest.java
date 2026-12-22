package com.agricontract.user.domain.model;

import com.agricontract.user.domain.exception.NotAnInspectorException;
import com.agricontract.user.domain.model.vo.Role;
import com.agricontract.user.domain.model.vo.UserId;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class UserProfileInspectorLicenceTest {

    private static final Instant NOW = Instant.parse("2026-12-22T03:00:00Z");
    private static final Instant JUNE = Instant.parse("2027-06-30T16:59:59.999Z");
    private static final Instant MARCH = Instant.parse("2027-03-31T16:59:59.999Z");
    private static final String ADMIN = "0e66c774-e2dd-42fb-9d4c-d8e4a2d20250";

    @Test
    void newInspector_hasNoRecordedLicence() {
        assertThat(staff(Role.INSPECTOR).isInspectorLicenceRecorded()).isFalse();
    }

    @Test
    void firstEntry_recordsTheLicence_andIsNeverAShortening() {
        UserProfile inspector = staff(Role.INSPECTOR);

        assertThat(inspector.setInspectorLicence(JUNE, null, NOW)).isFalse();

        assertThat(inspector.getAuthorizationExpiresAt()).isEqualTo(JUNE);
        assertThat(inspector.getInspectorLicenceRecordedAt()).isEqualTo(NOW);
        assertThat(inspector.isInspectorLicenceRecorded()).isTrue();
    }

    @Test
    void firstEntry_explicitNull_isALicenceWithNoExpiry() {
        UserProfile inspector = staff(Role.INSPECTOR);

        assertThat(inspector.setInspectorLicence(null, null, NOW)).isFalse();

        assertThat(inspector.getAuthorizationExpiresAt()).isNull();
        assertThat(inspector.isInspectorLicenceRecorded()).isTrue();
    }

    @Test
    void earlierExpiry_isAShortening_andNeedsAReason() {
        UserProfile inspector = recorded(JUNE);

        assertThatThrownBy(() -> inspector.setInspectorLicence(MARCH, "  ", NOW))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(inspector.getAuthorizationExpiresAt()).isEqualTo(JUNE);

        assertThat(inspector.setInspectorLicence(MARCH, "Licence suspended by the issuer", NOW)).isTrue();
        assertThat(inspector.getAuthorizationExpiresAt()).isEqualTo(MARCH);
    }

    @Test
    void anExpiryOnALicenceWithoutOne_isAShortening() {
        UserProfile inspector = recorded(null);

        assertThat(inspector.setInspectorLicence(JUNE, "Renewed with an end date", NOW)).isTrue();
    }

    @Test
    void laterOrSameOrNoExpiry_isNotAShortening_andNeedsNoReason() {
        UserProfile inspector = recorded(MARCH);

        assertThat(inspector.setInspectorLicence(JUNE, null, NOW)).isFalse();
        assertThat(inspector.setInspectorLicence(JUNE, null, NOW)).isFalse();
        assertThat(inspector.setInspectorLicence(null, null, NOW)).isFalse();
    }

    @Test
    void expiry_mustBeAfterNow() {
        UserProfile inspector = staff(Role.INSPECTOR);

        assertThatThrownBy(() -> inspector.setInspectorLicence(NOW, null, NOW))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(inspector.isInspectorLicenceRecorded()).isFalse();
    }

    @Test
    void otherStaffRole_isNotAnInspector() {
        assertThatThrownBy(() -> staff(Role.OPERATOR).setInspectorLicence(JUNE, null, NOW))
                .isInstanceOf(NotAnInspectorException.class);
    }

    private static UserProfile recorded(Instant expiresAt) {
        UserProfile inspector = staff(Role.INSPECTOR);
        inspector.setInspectorLicence(expiresAt, null, NOW.minusSeconds(86400));
        return inspector;
    }

    private static UserProfile staff(Role role) {
        return UserProfile.createStaff(new UserId("64a24041-1596-4474-b972-3b016f1a194d"), "Giam dinh", role,
                "i@example.test", ADMIN, NOW.minusSeconds(86400 * 30L));
    }
}

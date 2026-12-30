package com.agricontract.user.domain.model;

import com.agricontract.user.domain.model.vo.OrganizationReviewKind;
import com.agricontract.user.domain.model.vo.ApplicantCapacity;
import com.agricontract.user.domain.model.vo.MembershipStatus;
import com.agricontract.user.domain.model.vo.OrganizationPermission;
import com.agricontract.user.domain.model.vo.OrganizationType;
import com.agricontract.user.domain.model.vo.TradingRole;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OrganizationApplicationTest {

    private static final Instant NOW = Instant.parse("2026-12-22T03:00:00Z");
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 22);

    @Test
    void representative_holdsEveryPermission_withoutALetter() {
        OrganizationApplication a = submit(ApplicantCapacity.LEGAL_REPRESENTATIVE, "Hùng", "hung@example.test",
                Set.of(OrganizationPermission.TRADE), TODAY.plusMonths(3));
        assertThat(a.getRequestedPermissions()).isEqualTo(EnumSet.allOf(OrganizationPermission.class));
        assertThat(a.getAuthorizationExpiresOn()).isNull();
        assertThat(a.getLegalRepresentativeContact()).isNull();
        assertThat(a.getLegalRepresentativeName()).isEqualTo("Hùng");
        assertThat(submit(ApplicantCapacity.LEGAL_REPRESENTATIVE, null, null, null, null)
                .getLegalRepresentativeName()).isNull();
        assertThat(a.maskedBankAccount()).isEqualTo("******4567");
    }

    @Test
    void authorizedPerson_namesTheRepresentative_thePermissions_andAnEndWithin12Months() {
        assertThat(submit(ApplicantCapacity.AUTHORIZED_PERSON, "Hùng", "hung@example.test",
                Set.of(OrganizationPermission.SIGN), TODAY.plusMonths(12)).getRequestedPermissions())
                .containsExactly(OrganizationPermission.SIGN);
        assertThatThrownBy(() -> submit(ApplicantCapacity.AUTHORIZED_PERSON, null, null,
                Set.of(OrganizationPermission.SIGN), TODAY.plusMonths(1))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> submit(ApplicantCapacity.AUTHORIZED_PERSON, "Hùng", "hung@example.test", Set.of(),
                TODAY.plusMonths(1))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> submit(ApplicantCapacity.AUTHORIZED_PERSON, "Hùng", "hung@example.test",
                Set.of(OrganizationPermission.SIGN), TODAY.plusMonths(12).plusDays(1)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> submit(ApplicantCapacity.AUTHORIZED_PERSON, "Hùng", "hung@example.test",
                Set.of(OrganizationPermission.SIGN), TODAY)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void taxCodeDocumentsAndConfirmations_areChecked() {
        assertThatThrownBy(() -> OrganizationApplication.submit("a", "u", "031234567", OrganizationType.ENTERPRISE,
                TradingRole.SELLER, ApplicantCapacity.LEGAL_REPRESENTATIVE, null, null, null, null, "VCB", "001234", "CTY A",
                true, true, List.of("d"), NOW, TODAY)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> OrganizationApplication.submit("a", "u", "0312345678-001",
                OrganizationType.ENTERPRISE, TradingRole.SELLER, ApplicantCapacity.LEGAL_REPRESENTATIVE, null, null,
                null, null, "VCB", "001234", "CTY A", false, true, List.of("d"), NOW, TODAY))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> OrganizationApplication.submit("a", "u", "0312345678", OrganizationType.HOUSEHOLD,
                TradingRole.SELLER, ApplicantCapacity.LEGAL_REPRESENTATIVE, null, null, null, null, "VCB", "001234", "CTY A",
                true, true, List.of("d", "d"), NOW, TODAY)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void membership_signAndAdministerEndWithTheLetter_tradeStays_aSuspensionEndsAll() {
        Instant end = NOW.plusSeconds(3600);
        OrganizationMembership member = OrganizationMembership.authorized("org", "u",
                EnumSet.allOf(OrganizationPermission.class), end, NOW);
        assertThat(member.permissionsInEffect(end)).isEqualTo(EnumSet.allOf(OrganizationPermission.class));
        assertThat(member.permissionsInEffect(end.plusMillis(1))).containsExactly(OrganizationPermission.TRADE);
        OrganizationMembership signer = OrganizationMembership.authorized("org", "s",
                Set.of(OrganizationPermission.SIGN), end, NOW);
        assertThat(signer.permissionsInEffect(end.plusMillis(1))).isEmpty();

        OrganizationMembership root = OrganizationMembership.legalRepresentative("org", "r", NOW);
        assertThat(root.permissionsInEffect(NOW.plusSeconds(10L * 365 * 24 * 3600)))
                .isEqualTo(EnumSet.allOf(OrganizationPermission.class));
        assertThat(root.suspend("Yêu cầu khẩn cấp của người đại diện", "review-1",
                OrganizationReviewKind.REPRESENTATIVE_CHANGE, NOW)).isTrue();
        assertThat(root.getStatus()).isEqualTo(MembershipStatus.SUSPENDED);
        assertThat(root.getSuspensionReviewId()).isEqualTo("review-1");
        assertThat(root.permissionsInEffect(NOW)).isEmpty();
        assertThat(root.suspend("again", "review-2", OrganizationReviewKind.REPRESENTATIVE_CHANGE, NOW)).isFalse();
        assertThat(root.suspend("Công văn thu hồi", "review-3", OrganizationReviewKind.REPRESENTATIVE_REQUEST,
                NOW.plusSeconds(60))).isTrue();
        assertThat(root.getSuspensionReviewId()).isEqualTo("review-3");
        assertThat(root.getSuspensionReason()).isEqualTo("Công văn thu hồi");
        assertThat(root.getSuspendedAt()).isEqualTo(NOW);
        assertThat(root.suspend("again", "review-4", OrganizationReviewKind.REPRESENTATIVE_CHANGE, NOW)).isFalse();
        assertThat(root.suspend("again", "review-5", OrganizationReviewKind.REPRESENTATIVE_REQUEST, NOW)).isFalse();
        assertThat(root.getSuspensionReviewId()).isEqualTo("review-3");
        root.endSuspension();
        assertThat(root.getSuspensionReviewId()).isNull();
        assertThat(root.permissionsInEffect(NOW)).isEqualTo(EnumSet.allOf(OrganizationPermission.class));
    }

    @Test
    void addDocuments_limitsEachRequest_notTheTotal() {
        OrganizationApplication a = submit(ApplicantCapacity.LEGAL_REPRESENTATIVE, null, null, null, null);
        for (int round = 0; round < 3; round++) {
            List<String> more = new ArrayList<>();
            for (int i = 0; i < OrganizationApplication.MAX_DOCUMENTS; i++) {
                more.add("d" + round + "-" + i);
            }
            a.addDocuments(more);
        }
        assertThat(a.getDocumentIds()).hasSize(1 + 3 * OrganizationApplication.MAX_DOCUMENTS);
        List<String> tooMany = IntStream.range(0, OrganizationApplication.MAX_DOCUMENTS + 1)
                .mapToObj(i -> "x" + i).toList();
        assertThatThrownBy(() -> a.addDocuments(tooMany)).isInstanceOf(IllegalArgumentException.class);
    }

    private static OrganizationApplication submit(ApplicantCapacity capacity, String name, String contact,
                                                  Set<OrganizationPermission> permissions, LocalDate end) {
        return OrganizationApplication.submit("a", "u", "0312345678", OrganizationType.ENTERPRISE,
                TradingRole.SELLER, capacity, name, contact, permissions, end, "VCB", "0001234567", "CTY A", true, true,
                List.of("d"), NOW, TODAY);
    }
}

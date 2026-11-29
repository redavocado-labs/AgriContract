package com.agricontract.inspection;

import com.agricontract.inspection.application.port.InspectorEligibilityPort;
import com.agricontract.inspection.application.readmodel.InspectorAssignment;
import com.agricontract.inspection.application.usecase.ListInspectorAssignments;
import com.agricontract.inspection.domain.model.InspectorEligibility;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@SpringBootTest(properties = {"SERVICE_INTERNAL_SECRET=test", "GATEWAY_INTERNAL_SECRET=test",
        "VIETNAM_HOLIDAYS=2026-01-01", "inspection.assignment.scheduler-enabled=false",
        "inspection.dlq-monitor.enabled=false", "spring.rabbitmq.listener.simple.auto-startup=false",
        "management.health.rabbit.enabled=false"})
@Testcontainers
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class InspectorAssignmentListIntegrationTest {
    @Container static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0.42");
    @DynamicPropertySource static void database(DynamicPropertyRegistry properties) {
        properties.add("spring.datasource.url", () -> MYSQL.getJdbcUrl()
                + (MYSQL.getJdbcUrl().contains("?") ? "&" : "?")
                + "connectionTimeZone=UTC&forceConnectionTimeZoneToSession=true");
        properties.add("spring.datasource.username", MYSQL::getUsername);
        properties.add("spring.datasource.password", MYSQL::getPassword);
    }

    private static final Instant NOW = Instant.parse("2026-11-20T10:11:12.123456Z");
    private final String inspector = id();
    private final String otherInspector = id();
    @Autowired JdbcTemplate jdbc;
    @Autowired ListInspectorAssignments list;
    @MockBean InspectorEligibilityPort users;
    @MockBean Clock clock;

    @BeforeEach void setup() {
        jdbc.update("DELETE FROM inspection_report");
        jdbc.update("DELETE FROM level1_5_inspection_assignment");
        when(clock.instant()).thenReturn(NOW);
        when(users.load(inspector)).thenReturn(new InspectorEligibility(inspector, "INSPECTOR", "VERIFIED", null));
        authenticate(inspector, "INSPECTOR");
    }

    @AfterEach void clearAuthentication() {
        SecurityContextHolder.clearContext();
        RequestContextHolder.resetRequestAttributes();
    }

    @Test void noAssignmentsReturnsEmptyList() {
        assertThat(list.list()).isEmpty();
    }

    @Test void activeAssignmentIsPendingWithPersistedDeadlineAndMicrosecondTimestamps() {
        String commission = assignment(inspector, id(), id(), NOW, null);
        var item = list.list().getFirst();
        assertThat(item.commissionId()).isEqualTo(commission);
        assertThat(item.assignedAt()).isEqualTo(NOW);
        assertThat(item.reportDueAt()).isEqualTo(NOW.plusSeconds(86400));
        assertThat(item.reportDueAt()).isEqualTo(jdbc.queryForObject(
                "SELECT report_due_at FROM level1_5_inspection_assignment WHERE commission_id=?",
                Timestamp.class, commission).toInstant());
        assertThat(item.endedAt()).isNull();
        assertThat(item.status()).isEqualTo(InspectorAssignment.Status.PENDING);
    }

    @Test void confirmedReportMakesOnlyItsCommissionSubmitted() {
        String contract = id();
        String milestone = id();
        String first = assignment(inspector, contract, milestone, NOW.minusSeconds(3600), NOW);
        String second = assignment(inspector, contract, milestone, NOW.plusSeconds(1), null);
        report(first, contract, milestone, inspector);
        assertThat(list.list()).extracting(InspectorAssignment::commissionId)
                .containsExactly(second, first);
        assertThat(list.list()).extracting(InspectorAssignment::status)
                .containsExactly(InspectorAssignment.Status.PENDING, InspectorAssignment.Status.SUBMITTED);
    }

    @Test void anotherInspectorsAssignmentsAndReportsNeverAppear() {
        String contract = id();
        String milestone = id();
        String first = assignment(otherInspector, contract, milestone, NOW.minusSeconds(3600), NOW);
        report(first, contract, milestone, otherInspector);
        String own = assignment(inspector, contract, milestone, NOW.plusSeconds(1), null);
        assertThat(list.list()).extracting(InspectorAssignment::commissionId).containsExactly(own);
        assertThat(list.list().getFirst().status()).isEqualTo(InspectorAssignment.Status.PENDING);
    }

    @Test void spoofedInspectorHeaderCannotChangePrincipalScopedQuery() {
        var request = new MockHttpServletRequest();
        request.addHeader("X-User-Id", otherInspector);
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        assignment(otherInspector, id(), id(), NOW.minusSeconds(1), null);
        String own = assignment(inspector, id(), id(), NOW, null);
        assertThat(list.list()).extracting(InspectorAssignment::commissionId).containsExactly(own);
    }

    @Test void endedBeforeDeadlineWithoutReportIsCancelledAndRetainsEndTime() {
        String commission = assignment(inspector, id(), id(), NOW.minusSeconds(3600), NOW);
        var item = list.list().getFirst();
        assertThat(item.commissionId()).isEqualTo(commission);
        assertThat(item.endedAt()).isEqualTo(NOW);
        assertThat(item.status()).isEqualTo(InspectorAssignment.Status.CANCELLED);
    }

    @Test void endedExactlyAtDeadlineIsExpired() {
        String commission = id();
        assignment(commission, inspector, id(), id(), NOW, NOW.plusSeconds(86400), NOW.plusSeconds(86400));
        assertThat(list.list().getFirst().status()).isEqualTo(InspectorAssignment.Status.EXPIRED);
    }

    @Test void endedAfterDeadlineIsExpired() {
        String commission = id();
        assignment(commission, inspector, id(), id(), NOW, NOW.plusSeconds(86400), NOW.plusSeconds(86401));
        assertThat(list.list().getFirst().status()).isEqualTo(InspectorAssignment.Status.EXPIRED);
    }

    @Test void activeConfirmedReportIsSubmitted() {
        String contract = id();
        String milestone = id();
        String commission = assignment(inspector, contract, milestone, NOW.minusSeconds(3600), null);
        report(commission, contract, milestone, inspector);
        assertThat(list.list().getFirst().status()).isEqualTo(InspectorAssignment.Status.SUBMITTED);
    }

    @Test void multipleAssignmentsHaveDeterministicTieBreakingAndQueryDoesNotWrite() {
        String low = "00000000-0000-0000-0000-000000000001";
        String high = "00000000-0000-0000-0000-000000000002";
        assignment(low, inspector, id(), id(), NOW, null);
        assignment(high, inspector, id(), id(), NOW, null);
        int before = jdbc.queryForObject("SELECT COUNT(*) FROM level1_5_inspection_assignment", Integer.class);
        assertThat(list.list()).extracting(InspectorAssignment::commissionId).containsExactly(high, low);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM level1_5_inspection_assignment", Integer.class))
                .isEqualTo(before);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM inspection_report", Integer.class)).isZero();
    }

    @Test void expiredInspectorCanQueryOnlyOwnAssignments() {
        when(users.load(inspector)).thenReturn(new InspectorEligibility(inspector, "INSPECTOR", "VERIFIED", NOW));
        assignment(otherInspector, id(), id(), NOW.plusSeconds(1), null);
        String own = assignment(inspector, id(), id(), NOW, null);
        assertThat(list.list()).extracting(InspectorAssignment::commissionId).containsExactly(own);
        verifyNoInteractions(users);
    }

    @ParameterizedTest
    @ValueSource(strings = {"OPERATOR", "ARBITRATOR", "ADMIN", "BUYER", "SELLER"})
    void nonInspectorRolesCannotQuery(String role) {
        authenticate(inspector, role);
        assertThatThrownBy(list::list).isInstanceOf(AccessDeniedException.class);
        verifyNoInteractions(users);
    }

    @Test void missingAuthenticationCannotQuery() {
        SecurityContextHolder.clearContext();
        assertThatThrownBy(list::list).isInstanceOf(AuthenticationCredentialsNotFoundException.class);
        verifyNoInteractions(users);
    }

    private static void authenticate(String actor, String role) {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                actor, null, List.of(new SimpleGrantedAuthority("ROLE_" + role))));
    }

    private String assignment(String owner, String contract, String milestone, Instant assigned, Instant ended) {
        String commission = id();
        assignment(commission, owner, contract, milestone, assigned, ended);
        return commission;
    }

    private void assignment(String commission, String owner, String contract, String milestone,
                            Instant assigned, Instant ended) {
        assignment(commission, owner, contract, milestone, assigned, assigned.plusSeconds(86400), ended);
    }

    private void assignment(String commission, String owner, String contract, String milestone,
                            Instant assigned, Instant due, Instant ended) {
        jdbc.update("""
                INSERT INTO level1_5_inspection_assignment
                (commission_id,contract_id,milestone_id,inspector_id,assigned_at,ended_at,
                 assigned_by_service,report_due_business_days,report_due_at,free_cancel_until)
                VALUES (?,?,?,?,?,?,'test',1,?,?)
                """, commission, contract, milestone, owner, Timestamp.from(assigned),
                ended == null ? null : Timestamp.from(ended), Timestamp.from(due),
                Timestamp.from(assigned.plusSeconds(3600)));
    }

    private void report(String commission, String contract, String milestone, String owner) {
        jdbc.update("""
                INSERT INTO inspection_report
                (report_id,l15_commission_id,contract_id,milestone_id,inspector_id,tier,status,content,
                 normalized_result,report_file_hash,result_hash,report_hash,confirmed_at,created_at)
                VALUES (?,?,?,?,?,'LEVEL_1_5','CONFIRMED','{}','{}',?,?,?,?,?)
                """, id(), commission, contract, milestone, owner,
                "a".repeat(64), "b".repeat(64), "c".repeat(64),
                Timestamp.from(NOW.minusSeconds(1)), Timestamp.from(NOW));
    }

    private static String id() { return UUID.randomUUID().toString(); }
}

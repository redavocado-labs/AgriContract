package com.agricontract.inspection;

import com.agricontract.inspection.application.dto.StoredFile;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static com.agricontract.inspection.Level2IntakeFixtures.*;
import com.agricontract.inspection.application.exception.Level2IntakeException;
import com.agricontract.inspection.application.port.*;
import com.agricontract.inspection.application.usecase.ReviewLevel2Reports;
import com.agricontract.inspection.application.usecase.Level2ReportIntake;
import com.agricontract.inspection.application.dto.Email;
import com.agricontract.inspection.infrastructure.config.Level2IntakeConfiguration;
import com.agricontract.inspection.infrastructure.files.*;
import com.agricontract.inspection.infrastructure.messaging.Level2FileEventsConsumer;
import com.agricontract.inspection.infrastructure.messaging.Level2RequestedHandler;
import com.agricontract.inspection.infrastructure.client.InternalUserEligibilityClient;
import com.agricontract.inspection.infrastructure.persistence.*;
import com.agricontract.inspection.infrastructure.security.Level2Operator;
import com.agricontract.inspection.infrastructure.web.Level2ReviewRequestParser;
import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import com.networknt.schema.*;
import java.io.ByteArrayInputStream;
import java.nio.file.Path;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.test.mock.mockito.SpyBean;
import com.agricontract.eventing.outbox.OutboxWriter;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.*;
import org.springframework.test.web.servlet.*;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.*;

@SpringBootTest(properties={"SERVICE_INTERNAL_SECRET=test-service-secret","GATEWAY_INTERNAL_SECRET=test-gateway-secret",
        "inspection.level2.intake-address=intake@example.org",
        "VIETNAM_HOLIDAYS=2026-01-01","spring.rabbitmq.listener.simple.auto-startup=false","management.health.rabbit.enabled=false",
        "inspection.assignment.scheduler-enabled=false","inspection.dlq-monitor.enabled=false","agricontract.eventing.outbox.enabled=false"})
@AutoConfigureMockMvc @Testcontainers @DirtiesContext(classMode=DirtiesContext.ClassMode.AFTER_CLASS)
class Level2IntakeIntegrationTest {
    @Container static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0.42")
            .withUrlParam("connectionTimeZone","UTC").withUrlParam("forceConnectionTimeZoneToSession","true");
    @DynamicPropertySource static void db(DynamicPropertyRegistry p) {
        p.add("spring.datasource.url",MYSQL::getJdbcUrl);p.add("spring.datasource.username",MYSQL::getUsername);p.add("spring.datasource.password",MYSQL::getPassword);
    }
    @Autowired MockMvc mvc; @Autowired JdbcTemplate jdbc;
    @Autowired Level2FileEventsConsumer consumer; @Autowired JdbcLevel2IntakeStore store;
    @Autowired TransactionRunner transactions; @Autowired ReviewLevel2Reports workflow;
    @Autowired Level2ReportIntake intake;
    @Autowired Level2IntakeFiles fileAdapter; @Autowired FileAttachmentRecovery attachments; @Autowired Level2Operator operator;
    @Autowired Level2RequestedHandler commissioning;
    @MockBean InternalUserEligibilityClient users;
    @SpyBean OutboxWriter outbox;
    @MockBean FileServiceClient files;
    private final ObjectMapper json = new ObjectMapper();
    private static final String BASE="/api/v1/admin/inspections/level2",ACTOR=Level2Fixtures.uuid();
    @BeforeEach void reset() {
        for(String table:List.of("level2_email_notice","level2_manual_report_file","level2_file_receipt","inspection_report",
                "level1_5_inspection_assignment","level2_inspection_commission","level2_intake_idempotency","event_outbox","processed_event",
                "level2_allowlist_idempotency","level2_inspector_allowlist")) jdbc.update("DELETE FROM "+table);
        when(files.getReady(anyString())).thenReturn(new byte[]{1,2,3});
    }
    @AfterEach void clear() { SecurityContextHolder.clearContext(); }
    private MockHttpServletRequestBuilder auth(MockHttpServletRequestBuilder request,String role) {
        return request.header("X-Gateway-Secret","test-gateway-secret").header("X-User-Role",role).header("X-User-Id",ACTOR);
    }
    private MockHttpServletRequestBuilder command(String path,String body,String key) {
        return auth(post(BASE+path),"OPERATOR").header("Idempotency-Key",key).contentType("application/json").content(body);
    }
    private String commission(String status,String caseId) {
        var c=Level2Fixtures.commission();new JdbcLevel2Commissions(jdbc).insertIfAbsent(c);
        jdbc.update("UPDATE level2_inspection_commission SET status=?,intake_case_id=? WHERE commission_id=?",status,caseId,c.id());return c.id();
    }
    private String ingest(String subject) {
        String file=Level2Fixtures.uuid();consumer.accept(message(event("file.ready",ready(file,subject))));
        String report=jdbc.queryForObject("SELECT report_id FROM inspection_report WHERE report_file_id=?",String.class,file);
        // Existing review scenarios start after an operator has opened the report.
        jdbc.update("UPDATE inspection_report SET opened_by_operator_id=?,opened_at=CURRENT_TIMESTAMP(6) WHERE report_id=?", ACTOR, report);
        return report;
    }
    private void directActor(String role) {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(ACTOR,"",List.of(new SimpleGrantedAuthority("ROLE_"+role))));
    }
    @Test void downloadingOpensReportAndReviewRequiresOpening() throws Exception {
        String c=commission("CASE_ID_CONFIRMED","OPEN-42"), r=ingest("Report (OPEN-42)");
        String file=jdbc.queryForObject("SELECT report_file_id FROM inspection_report WHERE report_id=?",String.class,r);
        jdbc.update("UPDATE inspection_report SET opened_by_operator_id=NULL,opened_at=NULL WHERE report_id=?",r);
        var review=command("/reports/"+r+"/review",review("APPROVE",c),"open-review");
        mvc.perform(review).andExpect(status().isConflict());
        mvc.perform(auth(get(BASE+"/reports/"+r+"/file"),"BUYER")).andExpect(status().isForbidden());
        when(files.read(file)).thenThrow(new Level2IntakeException(503,"DEPENDENCY_UNAVAILABLE"));
        mvc.perform(auth(get(BASE+"/reports/"+r+"/file"),"OPERATOR")).andExpect(status().isServiceUnavailable());
        assertThat(jdbc.queryForObject("SELECT opened_at FROM inspection_report WHERE report_id=?",java.sql.Timestamp.class,r)).isNull();
        doReturn(new com.agricontract.inspection.application.dto.FileContent("application/pdf",new byte[]{1,2,3})).when(files).read(file);
        mvc.perform(auth(get(BASE+"/reports/"+r+"/file"),"OPERATOR"))
                .andExpect(status().isOk()).andExpect(header().string("Content-Type","application/pdf"))
                .andExpect(header().string("Content-Disposition","inline; filename=\"inspection-report-"+file+".pdf\""))
                .andExpect(header().string("Cache-Control","private, no-store"));
        var opened=jdbc.queryForObject("SELECT opened_at FROM inspection_report WHERE report_id=?",java.sql.Timestamp.class,r);
        mvc.perform(auth(get(BASE+"/reports/"+r+"/file"),"OPERATOR")).andExpect(status().isOk());
        assertThat(jdbc.queryForObject("SELECT opened_at FROM inspection_report WHERE report_id=?",java.sql.Timestamp.class,r)).isEqualTo(opened);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM inspection_report_file_read_audit WHERE report_id=?",Integer.class,r)).isEqualTo(2);
        mvc.perform(review).andExpect(status().isNoContent());
        mvc.perform(review).andExpect(status().isNoContent());
        mvc.perform(auth(get(BASE+"/reports/"+Level2Fixtures.uuid()+"/file"),"OPERATOR")).andExpect(status().isNotFound());
    }
    @Test void concurrentDownloadsKeepOneFirstOpeningAndBothAudits() throws Exception {
        String r=ingest("unmatched"), file=jdbc.queryForObject("SELECT report_file_id FROM inspection_report WHERE report_id=?",String.class,r);
        jdbc.update("UPDATE inspection_report SET opened_by_operator_id=NULL,opened_at=NULL WHERE report_id=?",r);
        var rendezvous=new CountDownLatch(2);
        when(files.read(file)).thenAnswer(invocation -> {
            rendezvous.countDown();
            if (!rendezvous.await(10,TimeUnit.SECONDS)) throw new IllegalStateException("download timeout");
            return new com.agricontract.inspection.application.dto.FileContent("image/jpeg",new byte[]{1});
        });
        String second=Level2Fixtures.uuid();
        try (var pool=Executors.newFixedThreadPool(2)) {
            var first=pool.submit(() -> mvc.perform(auth(get(BASE+"/reports/"+r+"/file"),"OPERATOR")).andReturn().getResponse().getStatus());
            var other=pool.submit(() -> mvc.perform(get(BASE+"/reports/"+r+"/file").header("X-Gateway-Secret","test-gateway-secret")
                    .header("X-User-Role","OPERATOR").header("X-User-Id",second)).andReturn().getResponse().getStatus());
            assertThat(first.get(30,TimeUnit.SECONDS)).isEqualTo(200);
            assertThat(other.get(30,TimeUnit.SECONDS)).isEqualTo(200);
        }
        assertThat(jdbc.queryForObject("SELECT opened_by_operator_id FROM inspection_report WHERE report_id=?",String.class,r)).isIn(ACTOR,second);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM inspection_report_file_read_audit WHERE report_id=?",Integer.class,r)).isEqualTo(2);
    }
    @Test void grandfatheredCommissionFlowsThroughNoticeConfirmationAndEmailIntake() throws Exception {
        String organisations="/api/v1/inspections/level2-organisations";
        var created=mvc.perform(auth(post(organisations),"ADMIN").header("Idempotency-Key","create-org")
                .contentType("application/json").content("""
                    {"name":"Signed Org","requestEmail":"org@example.org","certificateNumber":"cert","lookupSource":"ILAC"}
                    """)).andExpect(status().isCreated()).andReturn();
        var organisation=json.readTree(created.getResponse().getContentAsString());schema(organisation,"Level2Organisation");
        var signed=Level2Fixtures.request();
        mvc.perform(auth(patch(organisations+"/"+organisation.path("organisationId").asText()),"ADMIN")
                .header("Idempotency-Key","deactivate-org").contentType("application/json").content("{\"active\":false}"))
                .andExpect(status().isOk());
        mvc.perform(get("/internal/v1/inspections/level2-organisations/active").param("name",signed.org())
                .header("X-Internal-Secret","test-service-secret")).andExpect(status().isNotFound());
        mvc.perform(auth(get(organisations),"BUYER")).andExpect(content().json("[]"));
        when(users.get(signed.buyerId())).thenReturn("buyer@example.org");
        when(users.get(signed.sellerId())).thenReturn("seller@example.org");
        var command=Level2Fixtures.event(signed);commissioning.accept(command);commissioning.accept(command);
        String c=jdbc.queryForObject("SELECT commission_id FROM level2_inspection_commission",String.class);
        assertThat(jdbc.queryForMap("SELECT org,request_email,breach_case_id FROM level2_inspection_commission"))
                .containsEntry("org",signed.org()).containsEntry("request_email","org@example.org").containsEntry("breach_case_id",signed.breachCaseId());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM processed_event",Integer.class)).isEqualTo(1);
        String earlyReport=ingest("Report (EXT-42)");
        var evidence=jdbc.queryForMap("SELECT commission_id,report_file_hash FROM inspection_report WHERE report_id=?",earlyReport);
        assertThat(evidence.get("commission_id")).isNull();
        var p=email("Case ID: EXT-42");p.put("snippet","Acknowledged");var notice=event("file.email_notice",p);consumer.accept(message(notice));
        mvc.perform(auth(get(BASE+"/email-notices"),"OPERATOR")).andExpect(jsonPath("$[0].suggestedCommissionId").value(c));
        String confirmation="{\"caseId\":\"EXT-42\",\"emailNoticeId\":\""+notice.eventId()+"\"}";
        var confirmed=mvc.perform(command("/commissions/"+c+"/case-id",confirmation,"confirm-case")).andExpect(status().isOk()).andReturn();
        schema(json.readTree(confirmed.getResponse().getContentAsString()),"Level2Commission");
        assertThat(jdbc.queryForMap("SELECT commission_id,report_file_hash FROM inspection_report WHERE report_id=?",earlyReport)).isEqualTo(evidence);
        String matched=ingest("Report (EXT-42)");
        assertThat(jdbc.queryForObject("SELECT commission_id FROM inspection_report WHERE report_id=?",String.class,matched)).isEqualTo(c);
        assertThat(jdbc.queryForObject("SELECT status FROM level2_inspection_commission WHERE commission_id=?",String.class,c)).isEqualTo("REPORT_UNDER_REVIEW");
        var listing=mvc.perform(auth(get(BASE+"/commissions"),"OPERATOR")).andExpect(status().isOk()).andReturn();
        schema(json.readTree(listing.getResponse().getContentAsString()).get(0),"Level2Commission");
        mvc.perform(command("/reports/"+earlyReport+"/review",review("REJECT",c),"reject")).andExpect(status().isNoContent());
        mvc.perform(command("/reports/"+matched+"/review",review("APPROVE",c),"approve")).andExpect(status().isNoContent());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM event_outbox",Integer.class)).isEqualTo(3);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM event_outbox WHERE event_type='inspection.report_confirmed'",Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM inspection_report WHERE status='CONFIRMED' AND report_hash IS NOT NULL",Integer.class)).isEqualTo(1);
    }
    @Test void intakeFreezesHashRetainsFailedSpfAndOriginalMetadataWithoutPublishing() throws Exception {
        String report=ingest("no confirmed case");var row=jdbc.queryForMap("SELECT * FROM inspection_report WHERE report_id=?",report);
        assertThat(row).containsEntry("status","PENDING_REVIEW").containsEntry("commission_id",null).containsEntry("contract_id",null)
                .containsEntry("milestone_id",null).containsEntry("report_hash",null).containsEntry("result_hash",null).containsEntry("spf_dkim_result","FAIL");
        assertThat(((java.sql.Timestamp)row.get("received_at")).toInstant()).isEqualTo(Instant.parse(RECEIVED));
        var response=mvc.perform(auth(get(BASE+"/reports"),"OPERATOR")).andExpect(status().isOk()).andReturn();
        var pending=json.readTree(response.getResponse().getContentAsString()).get(0);schema(pending,"Level2PendingReport");
        assertThat(pending.path("receivedAt").asText()).isEqualTo(RECEIVED);
        assertThat(pending.path("reportFileHash").asText()).isEqualTo(com.agricontract.inspection.domain.service.InspectionHashes.calculateFileHash(new byte[]{1,2,3}));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM event_outbox",Integer.class)).isZero();
    }
    @Test void rejectionRestoresConfirmedCaseLifecycle() {
        String c=commission("CASE_ID_CONFIRMED","CASE-42"), r=ingest("Report (CASE-42)");
        directActor("OPERATOR");
        localReview().review(r,"reject",new Level2ReviewRequestParser().review(review("REJECT",c)));
        assertThat(jdbc.queryForObject("SELECT status FROM level2_inspection_commission WHERE commission_id=?",String.class,c))
                .isEqualTo("CASE_ID_CONFIRMED");
    }
    @Test void differentEventIdsForSameFileCannotChangeMetadataHashOrAssociation() {
        String c=commission("CASE_ID_CONFIRMED","JOB-123"),file=Level2Fixtures.uuid();var first=event("file.ready",ready(file,"Report JOB-123"));consumer.accept(message(first));
        var before=jdbc.queryForMap("SELECT * FROM inspection_report");consumer.accept(message(first));when(files.getReady(file)).thenReturn(new byte[]{9});
        consumer.accept(message(event("file.ready",ready(file,"different"))));
        assertThat(jdbc.queryForMap("SELECT * FROM inspection_report")).isEqualTo(before).containsEntry("commission_id",c);verify(files,times(1)).getReady(file);
    }
    @Test void onlyExactDomainConfirmedCaseAndUniqueEvidenceCanMatch() {
        commission("CASE_ID_CONFIRMED","CASE-123");String correct=commission("CASE_ID_CONFIRMED","CASE-456");
        for(String subject:List.of("CASE-123 and CASE-456","CASE-1234")) {
            String r=ingest(subject);assertThat(jdbc.queryForObject("SELECT commission_id FROM inspection_report WHERE report_id=?",String.class,r)).isNull();
        }
        String r=ingest("Report (CASE-456)");assertThat(jdbc.queryForObject("SELECT commission_id FROM inspection_report WHERE report_id=?",String.class,r)).isEqualTo(correct);
        var p=ready(Level2Fixtures.uuid(),"CASE-456");var meta=email("CASE-456");meta.put("senderDomain","sub.example.org");p.put("emailMeta",meta);consumer.accept(message(event("file.ready",p)));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM inspection_report WHERE commission_id IS NOT NULL",Integer.class)).isEqualTo(1);
    }
    @Test void noticesDeduplicateWithoutFilesAndSuggestionsRequireExplicitConfirmation() throws Exception {
        String c=commission("REQUESTED",null);var p=email("Case ID: EXT-42");p.put("snippet","Acknowledged");var notice=event("file.email_notice",p);
        consumer.accept(message(notice));consumer.accept(message(notice));
        var response=mvc.perform(auth(get(BASE+"/email-notices"),"OPERATOR")).andExpect(status().isOk()).andReturn();var item=json.readTree(response.getResponse().getContentAsString()).get(0);schema(item,"Level2EmailNotice");
        assertThat(item.path("suggestedCommissionId").asText()).isEqualTo(c);assertThat(item.path("suggestedCaseId").asText()).isEqualTo("EXT-42");
        assertThat(jdbc.queryForObject("SELECT status FROM level2_inspection_commission",String.class)).isEqualTo("REQUESTED");verifyNoInteractions(files);
        String breach=jdbc.queryForObject("SELECT breach_case_id FROM level2_inspection_commission",String.class);
        String body="{\"caseId\":\"EXT-42\",\"emailNoticeId\":\""+notice.eventId()+"\"}";
        var confirmed=mvc.perform(command("/commissions/"+c+"/case-id",body,"ack")).andExpect(status().isOk()).andReturn();schema(json.readTree(confirmed.getResponse().getContentAsString()),"Level2Commission");
        mvc.perform(command("/commissions/"+c+"/case-id",body,"ack")).andExpect(status().isOk()).andExpect(content().string(confirmed.getResponse().getContentAsString()));
        mvc.perform(command("/commissions/"+c+"/case-id",body.replace("EXT-42","EXT-43"),"ack")).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_REUSED"));
        assertThat(jdbc.queryForObject("SELECT breach_case_id FROM level2_inspection_commission",String.class)).isEqualTo(breach);
        assertThat(jdbc.queryForObject("SELECT case_id_confirmed_by_operator_id FROM level2_inspection_commission",String.class)).isEqualTo(ACTOR);
        mvc.perform(auth(get(BASE+"/email-notices"),"OPERATOR")).andExpect(content().json("[]"));
        mvc.perform(auth(get(BASE+"/email-notices").param("handled","true"),"OPERATOR")).andExpect(jsonPath("$[0].handled").value(true));
    }
    @Test void ambiguousNoticesAndCaseIdConflictsNeverAssign() throws Exception {
        String c=commission("REQUESTED",null);commission("REQUESTED",null);var p=email("Case: EXT-12");p.put("snippet","Case: OTHER-9");consumer.accept(message(event("file.email_notice",p)));
        mvc.perform(auth(get(BASE+"/email-notices"),"OPERATOR")).andExpect(jsonPath("$[0].suggestedCommissionId").isEmpty()).andExpect(jsonPath("$[0].suggestedCaseId").isEmpty());
        commission("CASE_ID_CONFIRMED","TAKEN");mvc.perform(command("/commissions/"+c+"/case-id","{\"caseId\":\"TAKEN\"}","collision")).andExpect(status().isConflict());
        mvc.perform(command("/commissions/"+c+"/case-id","{\"caseId\":\"new\",\"emailNoticeId\":\""+Level2Fixtures.uuid()+"\"}","missing")).andExpect(status().isNotFound());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM level2_intake_idempotency",Integer.class)).isZero();
    }
    @Test void reassociationIsRejectedAndCorrectMatchCanBeApproved() throws Exception {
        String auto=commission("CASE_ID_CONFIRMED","R-1"),other=commission("REQUESTED",null),r=ingest("R-1");
        mvc.perform(command("/reports/"+r+"/review",review("APPROVE",other),"mismatch")).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("COMMISSION_MISMATCH"));
        mvc.perform(command("/reports/"+r+"/review",review("APPROVE",Level2Fixtures.uuid()),"unknown-mismatch")).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("COMMISSION_MISMATCH"));
        assertThat(jdbc.queryForMap("SELECT status,commission_id,report_hash,normalized_result FROM inspection_report"))
                .containsEntry("status","PENDING_REVIEW").containsEntry("commission_id",auto).containsEntry("report_hash",null).containsEntry("normalized_result",null);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM event_outbox",Integer.class)).isZero();assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM level2_intake_idempotency",Integer.class)).isZero();
        mvc.perform(command("/reports/"+r+"/review",review("APPROVE",auto),"approve")).andExpect(status().isNoContent());
        assertThat(jdbc.queryForObject("SELECT status FROM inspection_report",String.class)).isEqualTo("CONFIRMED");
    }
    private ReviewLevel2Reports localReview() {
        return workflow;
    }
    @Test void rejectionIsTerminalWithoutAnyRemoteContextOrConfirmationEvent() {
        String c=commission("REQUESTED",null),r=ingest("unmatched");directActor("OPERATOR");
        String hash=jdbc.queryForObject("SELECT report_file_hash FROM inspection_report",String.class);var request=new Level2ReviewRequestParser().review(review("REJECT",c));
        localReview().review(r,"reject",request);localReview().review(r,"reject",request);
        assertThat(jdbc.queryForMap("SELECT * FROM inspection_report")).containsEntry("status","REJECTED").containsEntry("reviewed_by_operator_id",ACTOR)
                .containsEntry("report_file_hash",hash).containsEntry("report_hash",null).containsEntry("confirmed_by_operator_id",null);
        assertThatThrownBy(() -> localReview().review(r,"again",request)).hasMessage("REPORT_STATE_CONFLICT");
        assertThat(jdbc.queryForObject("SELECT status FROM level2_inspection_commission",String.class)).isEqualTo("REQUESTED");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM event_outbox",Integer.class)).isZero();
    }
    @Test void manualUploadFreezesBytesUsesActorAndDurablyDeduplicates() throws Exception {
        String c=commission("REQUESTED",null),file=Level2Fixtures.uuid();
        when(files.storeOnBehalfOf(any(),any(),any(),anyLong(),any())).thenAnswer(call -> {
            assertThat(call.getArgument(0,String.class)).isEqualTo(ACTOR);assertThat(call.getArgument(4,java.io.InputStream.class).readAllBytes()).containsExactly((byte)1,(byte)2,(byte)3);
            return new StoredFile(file,"PROCESSING");
        });
        for(int i=0;i<2;i++) {var response=mvc.perform(upload(c,new byte[]{1,2,3})).andExpect(status().isAccepted()).andReturn();schema(json.readTree(response.getResponse().getContentAsString()),"StoredFileAccepted");}
        verify(files,times(1)).storeOnBehalfOf(any(),any(),any(),anyLong(),any());
        mvc.perform(upload(c,new byte[]{4,5,6})).andExpect(status().isAccepted())
                .andExpect(content().json("{\"fileId\":\""+file+"\",\"status\":\"PROCESSING\"}"));
        String body="{\"fileId\":\""+file+"\",\"normalizedResult\":"+RESULT+"}";
        when(files.getReady(file)).thenReturn(new byte[]{9});mvc.perform(command("/commissions/"+c+"/manual-reports",body,"submit"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("REPORT_FILE_NOT_UPLOADED"));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM inspection_report",Integer.class)).isZero();
        when(files.getReady(file)).thenReturn(new byte[]{1,2,3});
        for(int i=0;i<2;i++)mvc.perform(command("/commissions/"+c+"/manual-reports",body,"submit")).andExpect(status().isCreated());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM inspection_report WHERE status='CONFIRMED' AND ingestion_source='OPERATOR_MANUAL'",Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM event_outbox WHERE event_type='inspection.report_confirmed'",Integer.class)).isEqualTo(1);
        attachments.confirmOne(file);attachments.confirmOne(file);verify(files,times(1)).confirmAttached(file);
    }
    private MockHttpServletRequestBuilder upload(String c,byte[] bytes) {return upload(c,bytes,"upload");}
    private MockHttpServletRequestBuilder upload(String c,byte[] bytes,String key) {return auth(post(BASE+"/commissions/"+c+"/manual-report-files"),"OPERATOR")
            .header("Idempotency-Key",key).header("Content-Length","3").contentType("application/pdf").content(bytes);}
    @Test void manualUploadRetrySurvivesTransitionToReportUnderReview() throws Exception {
        String c=commission("CASE_ID_CONFIRMED","CASE-1"), file=Level2Fixtures.uuid();
        when(files.storeOnBehalfOf(any(),any(),any(),anyLong(),any())).thenReturn(new StoredFile(file,"PROCESSING"));
        mvc.perform(upload(c,new byte[]{1,2,3})).andExpect(status().isAccepted())
                .andExpect(jsonPath("$.fileId").value(file));
        jdbc.update("UPDATE level2_inspection_commission SET status='REPORT_UNDER_REVIEW' WHERE commission_id=?",c);
        mvc.perform(upload(c,new byte[]{1,2,3})).andExpect(status().isAccepted())
                .andExpect(jsonPath("$.fileId").value(file));
        mvc.perform(upload(c,new byte[]{1,2,3},"new-key")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("COMMISSION_STATE_CONFLICT"));
        mvc.perform(upload(Level2Fixtures.uuid(),new byte[]{1,2,3})).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("LEVEL2_COMMISSION_NOT_FOUND"));
        verify(files,times(1)).storeOnBehalfOf(any(),any(),any(),anyLong(),any());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM level2_manual_report_file",Integer.class)).isEqualTo(1);
    }
    @ParameterizedTest
    @ValueSource(strings = {"REQUESTED", "CASE_ID_CONFIRMED"})
    void manualUploadAcceptsContractStates(String state) throws Exception {
        String c=commission(state, state.equals("REQUESTED") ? null : "CASE-1");
        when(files.storeOnBehalfOf(any(),any(),any(),anyLong(),any()))
                .thenReturn(new StoredFile(Level2Fixtures.uuid(),"PROCESSING"));
        mvc.perform(upload(c,new byte[]{1,2,3})).andExpect(status().isAccepted());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM level2_manual_report_file",Integer.class)).isEqualTo(1);
    }
    @Test void manualUploadRejectsCommissionUnderReviewBeforeStoring() throws Exception {
        String c=commission("REPORT_UNDER_REVIEW","CASE-1");
        mvc.perform(upload(c,new byte[]{1,2,3})).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("COMMISSION_STATE_CONFLICT"));
        verify(files,never()).storeOnBehalfOf(any(),any(),any(),anyLong(),any());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM level2_manual_report_file",Integer.class)).isZero();
    }
    @Test void manualUploadRechecksCommissionAfterRemoteStore() throws Exception {
        String c=commission("CASE_ID_CONFIRMED","CASE-1");
        when(files.storeOnBehalfOf(any(),any(),any(),anyLong(),any())).thenAnswer(call -> {
            jdbc.update("UPDATE level2_inspection_commission SET status='REPORT_UNDER_REVIEW' WHERE commission_id=?",c);
            return new StoredFile(Level2Fixtures.uuid(),"PROCESSING");
        });
        mvc.perform(upload(c,new byte[]{1,2,3})).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("COMMISSION_STATE_CONFLICT"));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM level2_manual_report_file",Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM level2_intake_idempotency",Integer.class)).isZero();
    }
    @Test void unavailableManualStorageRollsBackAndUnknownOrNotReadyFilesCannotSubmit() throws Exception {
        String c=commission("REQUESTED",null),file=Level2Fixtures.uuid();
        when(files.storeOnBehalfOf(any(),any(),any(),anyLong(),any())).thenThrow(new FileServiceClient.Unavailable("offline"));
        mvc.perform(upload(c,new byte[]{1,2,3})).andExpect(status().isServiceUnavailable());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM level2_intake_idempotency",Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM level2_manual_report_file",Integer.class)).isZero();
        String body="{\"fileId\":\""+file+"\",\"normalizedResult\":"+RESULT+"}";
        mvc.perform(command("/commissions/"+c+"/manual-reports",body,"submit")).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("REPORT_FILE_NOT_UPLOADED"));
        doReturn(new StoredFile(file,"PROCESSING")).when(files).storeOnBehalfOf(any(),any(),any(),anyLong(),any());
        mvc.perform(upload(c,new byte[]{1,2,3})).andExpect(status().isAccepted());
        when(files.getReady(file)).thenThrow(new FileServiceClient.NotReady());
        mvc.perform(command("/commissions/"+c+"/manual-reports",body,"submit")).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("REPORT_FILE_NOT_UPLOADED"));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM inspection_report",Integer.class)).isZero();
    }
    @Test void fileFailuresRollbackAndAttachmentRecoveryRetainsPendingEvidence() {
        String file=Level2Fixtures.uuid();var delivery=message(event("file.ready",ready(file,"report")));when(files.getReady(file)).thenThrow(new FileServiceClient.Unavailable("offline"));
        assertThatThrownBy(() -> consumer.accept(delivery)).isInstanceOf(FileServiceClient.Unavailable.class);assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM level2_file_receipt",Integer.class)).isZero();
        doReturn(new byte[]{1,2,3}).when(files).getReady(file);consumer.accept(delivery);
        doThrow(new FileServiceClient.Unavailable("offline")).doNothing().when(files).confirmAttached(file);attachments.confirmOne(file);
        assertThat(jdbc.queryForObject("SELECT attached_confirmed_at FROM level2_file_receipt",java.sql.Timestamp.class)).isNull();
        attachments.confirmOne(file);attachments.confirmOne(file);verify(files,times(2)).confirmAttached(file);
    }
    @Test void concurrentFileDeliveriesAndReviewsSerialize() throws Exception {
        String file=Level2Fixtures.uuid();race(() -> consumer.accept(message(event("file.ready",ready(file,"report")))));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM inspection_report",Integer.class)).isEqualTo(1);verify(files,atLeastOnce()).getReady(file);
        String c=commission("REQUESTED",null),r=jdbc.queryForObject("SELECT report_id FROM inspection_report",String.class);
        jdbc.update("UPDATE inspection_report SET opened_by_operator_id=?,opened_at=CURRENT_TIMESTAMP(6) WHERE report_id=?",ACTOR,r);
        var request=new Level2ReviewRequestParser().review(review("REJECT",c));var wins=new java.util.concurrent.atomic.AtomicInteger();
        race(() -> { directActor("OPERATOR");try {localReview().review(r,Level2Fixtures.uuid(),request);wins.incrementAndGet();}
            catch(Level2IntakeException conflict){assertThat(conflict.code()).isEqualTo("REPORT_STATE_CONFLICT");}finally{SecurityContextHolder.clearContext();} });
        assertThat(wins.get()).isEqualTo(1);assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM event_outbox",Integer.class)).isZero();
    }
    @Test void concurrentDownloadsHoldNoClaimAndOnlyOneReportCommits() throws Exception {
        String file=Level2Fixtures.uuid();
        var entered=new CountDownLatch(2); var release=new CountDownLatch(1);
        when(files.getReady(file)).thenAnswer(call -> {
            assertThat(org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
            entered.countDown();
            if (!release.await(15,TimeUnit.SECONDS)) throw new IllegalStateException("download gate timed out");
            return new byte[]{1,2,3};
        });
        try(var pool=Executors.newFixedThreadPool(2)) {
            var first=pool.submit(() -> consumer.accept(message(event("file.ready",ready(file,"report")))));
            var second=pool.submit(() -> consumer.accept(message(event("file.ready",ready(file,"report")))));
            try {
                assertThat(entered.await(15,TimeUnit.SECONDS)).isTrue();
                assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM level2_file_receipt",Integer.class)).isZero();
            } finally { release.countDown(); }
            first.get(25,TimeUnit.SECONDS);second.get(25,TimeUnit.SECONDS);
        }
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM level2_file_receipt",Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM inspection_report",Integer.class)).isEqualTo(1);
        verify(files,times(2)).getReady(file);
        doThrow(new FileServiceClient.Unavailable("offline")).when(files).getReady(file);
        consumer.accept(message(event("file.ready",ready(file,"report"))));
        verify(files,times(2)).getReady(file);
    }
    @Test void intakeRollsBackClaimOnInsertFailureAndRefusesEnclosingTransaction() {
        String file=Level2Fixtures.uuid(), eventId=Level2Fixtures.uuid();
        var invalid=new Email("example.org","PASS","report","invalid-date");
        assertThatThrownBy(() -> intake.attachment(eventId,file,invalid,"{}"))
                .isInstanceOf(java.time.DateTimeException.class);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM level2_file_receipt",Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM inspection_report",Integer.class)).isZero();
        assertThatThrownBy(() -> transactions.inTransaction(() -> intake.attachment(eventId,file,invalid,"{}")))
                .isInstanceOf(org.springframework.transaction.IllegalTransactionStateException.class);
        verify(files,times(1)).getReady(file);
        var valid=new Email("example.org","PASS","report","2026-10-23T03:00:00Z");
        intake.attachment(eventId,file,valid,"{}");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM level2_file_receipt",Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM inspection_report",Integer.class)).isEqualTo(1);
    }
    @Test void failedConcurrentDownloadIsAcknowledgedWhenAnotherDeliveryCommitted() throws Exception {
        String file=Level2Fixtures.uuid();
        var slowEntered=new CountDownLatch(1); var releaseFailure=new CountDownLatch(1);
        var calls=new java.util.concurrent.atomic.AtomicInteger();
        when(files.getReady(file)).thenAnswer(call -> {
            if (calls.getAndIncrement()==0) {
                slowEntered.countDown();
                if (!releaseFailure.await(15,TimeUnit.SECONDS)) throw new IllegalStateException("download gate timed out");
                throw new FileServiceClient.Unavailable("offline");
            }
            return new byte[]{1,2,3};
        });
        try(var pool=Executors.newSingleThreadExecutor()) {
            var slow=pool.submit(() -> consumer.accept(message(event("file.ready",ready(file,"report")))));
            try {
                assertThat(slowEntered.await(15,TimeUnit.SECONDS)).isTrue();
                consumer.accept(message(event("file.ready",ready(file,"report"))));
                assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM level2_file_receipt",Integer.class)).isEqualTo(1);
            } finally { releaseFailure.countDown(); }
            slow.get(25,TimeUnit.SECONDS);
        }
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM inspection_report",Integer.class)).isEqualTo(1);
    }
    private void race(Runnable work) throws Exception {var start=new CountDownLatch(1);try(var pool=Executors.newFixedThreadPool(2)) {
        var tasks=new ArrayList<Future<?>>();for(int i=0;i<2;i++)tasks.add(pool.submit(() -> {try{start.await();work.run();}catch(InterruptedException e){throw new RuntimeException(e);}}));
        start.countDown();for(var task:tasks)task.get(25,TimeUnit.SECONDS);
    }}
    @ParameterizedTest @ValueSource(strings={"BUYER","SELLER","INSPECTOR","ARBITRATOR","ADMIN"})
    void allSixOperationsRequireOperatorIncludingDirectCalls(String role) throws Exception {
        String c=Level2Fixtures.uuid(),r=Level2Fixtures.uuid();for(String path:List.of("/email-notices","/reports"))mvc.perform(auth(get(BASE+path),role)).andExpect(status().isForbidden());
        for(String path:List.of("/commissions/"+c+"/case-id","/reports/"+r+"/review","/commissions/"+c+"/manual-report-files","/commissions/"+c+"/manual-reports"))
            mvc.perform(auth(post(BASE+path),role).header("Idempotency-Key","key").contentType("application/json").content("{}")) .andExpect(status().isForbidden());
        directActor(role);assertThatThrownBy(workflow::pending).hasMessage("FORBIDDEN");assertThatThrownBy(() -> workflow.notices(false)).hasMessage("FORBIDDEN");
        assertThatThrownBy(() -> workflow.confirmCase(c,"key",null)).hasMessage("FORBIDDEN");assertThatThrownBy(() -> workflow.review(r,"key",null)).hasMessage("FORBIDDEN");
        assertThatThrownBy(() -> workflow.upload(c,"key","application/pdf",3,new ByteArrayInputStream(new byte[]{1,2,3}))).hasMessage("FORBIDDEN");
        assertThatThrownBy(() -> workflow.submit(c,"key",null)).hasMessage("FORBIDDEN");verifyNoInteractions(files);
    }
    @Test void validationAndUnknownIdentitiesUseFrozenErrors() throws Exception {
        String c=commission("REQUESTED",null),r=ingest("report");
        mvc.perform(command("/reports/"+r+"/review","{\"decision\":\"APPROVE\",\"commissionId\":\""+c+"\"}","no-result")).andExpect(status().isBadRequest());
        mvc.perform(command("/reports/"+r+"/review",review("APPROVE",c).replace("\"decision\"","\"fileId\":\"forged\",\"decision\""),"file")).andExpect(status().isBadRequest());
        mvc.perform(command("/reports/"+Level2Fixtures.uuid()+"/review",review("REJECT",c),"unknown-report")).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("REPORT_NOT_FOUND"));
        mvc.perform(command("/reports/"+r+"/review",review("REJECT",Level2Fixtures.uuid()),"unknown-commission")).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("LEVEL2_COMMISSION_NOT_FOUND"));
    }
    @Test void unmatchedConfirmationPreservesExactOrganisationAndCommitsOneEvent() throws Exception {
        String c=commission("REQUESTED",null),r=ingest("unmatched");String org=" Công ty CP Giám định \"Cafecontrol\" ";
        jdbc.update("UPDATE level2_inspection_commission SET org=? WHERE commission_id=?",org,c);
        String file=jdbc.queryForObject("SELECT report_file_id FROM inspection_report WHERE report_id=?",String.class,r);
        String hash=jdbc.queryForObject("SELECT report_file_hash FROM inspection_report WHERE report_id=?",String.class,r);
        String body=review("APPROVE",c);
        for(int i=0;i<2;i++)mvc.perform(command("/reports/"+r+"/review",body,"approve")).andExpect(status().isNoContent());
        assertConfirmed(r,org);
        assertThat(jdbc.queryForObject("SELECT report_file_hash FROM inspection_report WHERE report_id=?",String.class,r)).isEqualTo(hash);
        assertThat(jdbc.queryForObject("SELECT commission_id FROM inspection_report WHERE report_id=?",String.class,r)).isEqualTo(c);
        assertThat(jdbc.queryForObject("SELECT status FROM level2_inspection_commission WHERE commission_id=?",String.class,c)).isEqualTo("CONFIRMED");
        var before=jdbc.queryForMap("SELECT * FROM inspection_report WHERE report_id=?",r);
        consumer.accept(message(event("file.ready",ready(file,"changed metadata"))));
        assertThat(jdbc.queryForMap("SELECT * FROM inspection_report WHERE report_id=?",r)).isEqualTo(before);
        mvc.perform(command("/reports/"+r+"/review",body,"new-command")).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("REPORT_STATE_CONFLICT"));
        mvc.perform(command("/reports/"+r+"/review",body.replace("100.123","100.124"),"approve")).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_REUSED"));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM event_outbox",Integer.class)).isEqualTo(1);
    }
    @Test void anotherConfirmedReportBlocksANewOpenCommissionForTheMilestone() throws Exception {
        String first=commission("REQUESTED",null),a=ingest("first");
        mvc.perform(command("/reports/"+a+"/review",review("APPROVE",first),"first")).andExpect(status().isNoContent());
        String next=commission("REQUESTED",null),b=ingest("next");
        var ids=jdbc.queryForMap("SELECT contract_id,milestone_id FROM level2_inspection_commission WHERE commission_id=?",first);
        jdbc.update("UPDATE level2_inspection_commission SET contract_id=?,milestone_id=? WHERE commission_id=?",ids.get("contract_id"),ids.get("milestone_id"),next);
        mvc.perform(command("/reports/"+b+"/review",review("APPROVE",next),"next")).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("REPORT_STATE_CONFLICT"));
        assertThat(jdbc.queryForObject("SELECT status FROM inspection_report WHERE report_id=?",String.class,b)).isEqualTo("PENDING_REVIEW");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM event_outbox",Integer.class)).isEqualTo(1);
    }
    @ParameterizedTest @ValueSource(strings={"AUTO_EMAIL","OPERATOR_MANUAL"})
    void level15ConfirmationDoesNotBlockLevel2ButAnotherLevel2Does(String source) throws Exception {
        String c=commission("REQUESTED",null);
        var ids=jdbc.queryForMap("SELECT contract_id,milestone_id FROM level2_inspection_commission WHERE commission_id=?",c);
        String assignment=Level2Fixtures.uuid(),inspector=Level2Fixtures.uuid();
        jdbc.update("INSERT INTO level1_5_inspection_assignment (commission_id,contract_id,milestone_id,inspector_id,assigned_at,assigned_by_service,report_due_business_days,report_due_at,free_cancel_until) VALUES (?,?,?,?,CURRENT_TIMESTAMP(6),'test',1,CURRENT_TIMESTAMP(6),CURRENT_TIMESTAMP(6))",
                assignment,ids.get("contract_id"),ids.get("milestone_id"),inspector);
        jdbc.update("INSERT INTO inspection_report (report_id,l15_commission_id,contract_id,milestone_id,inspector_id,tier,status,content,normalized_result,report_file_hash,result_hash,report_hash,confirmed_at) VALUES (?,?,?,?,?,'LEVEL_1_5','CONFIRMED','{}','{}',?,?,?,CURRENT_TIMESTAMP(6))",
                Level2Fixtures.uuid(),assignment,ids.get("contract_id"),ids.get("milestone_id"),inspector,"a".repeat(64),"b".repeat(64),"c".repeat(64));
        if(source.equals("AUTO_EMAIL")) {
            String report=ingest("email");
            mvc.perform(command("/reports/"+report+"/review",review("APPROVE",c),"approve")).andExpect(status().isNoContent());
        } else {
            String file=Level2Fixtures.uuid();prepareManual(c,file);
            mvc.perform(command("/commissions/"+c+"/manual-reports",manualBody(file),"submit")).andExpect(status().isCreated());
        }
        String next=commission("REQUESTED",null),report=ingest("another email");
        jdbc.update("UPDATE level2_inspection_commission SET contract_id=?,milestone_id=? WHERE commission_id=?",ids.get("contract_id"),ids.get("milestone_id"),next);
        mvc.perform(command("/reports/"+report+"/review",review("APPROVE",next),"duplicate")).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("REPORT_STATE_CONFLICT"));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM inspection_report WHERE tier='LEVEL_2' AND status='CONFIRMED'",Integer.class)).isEqualTo(1);
    }
    @Test void twoOperatorsCannotConfirmCompetingReports() throws Exception {
        String c=commission("REQUESTED",null);String[] reports={ingest("one"),ingest("two")};
        var index=new java.util.concurrent.atomic.AtomicInteger();var wins=new java.util.concurrent.atomic.AtomicInteger();
        race(() -> {int i=index.getAndIncrement();SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(Level2Fixtures.uuid(),"",List.of(new SimpleGrantedAuthority("ROLE_OPERATOR"))));
            try {workflow.review(reports[i],"approve",new Level2ReviewRequestParser().review(review("APPROVE",c)));wins.incrementAndGet();}
            catch(Level2IntakeException conflict){assertThat(conflict.status()).isEqualTo(409);assertThat(conflict.code()).isIn("COMMISSION_STATE_CONFLICT","REPORT_STATE_CONFLICT");}
            finally{SecurityContextHolder.clearContext();}
        });
        assertThat(wins.get()).isEqualTo(1);assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM inspection_report WHERE status='CONFIRMED'",Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM event_outbox",Integer.class)).isEqualTo(1);
    }
    @Test void concurrentExactHttpIdentityReplaysOneConfirmation() throws Exception {
        String c=commission("REQUESTED",null),r=ingest("report");var request=new Level2ReviewRequestParser().review(review("APPROVE",c));
        race(() -> {directActor("OPERATOR");try{workflow.review(r,"same-key",request);}finally{SecurityContextHolder.clearContext();}});
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM event_outbox",Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM level2_intake_idempotency",Integer.class)).isEqualTo(1);assertConfirmed(r,"Signed Org");
    }
    @Test void manualAndEmailCompeteUnderTheSameMilestoneGuard() throws Exception {
        String c=commission("REQUESTED",null),r=ingest("email"),file=Level2Fixtures.uuid();prepareManual(c,file);
        var index=new java.util.concurrent.atomic.AtomicInteger();var wins=new java.util.concurrent.atomic.AtomicInteger();
        race(() -> {directActor("OPERATOR");try {
            if(index.getAndIncrement()==0)workflow.review(r,"email",new Level2ReviewRequestParser().review(review("APPROVE",c)));
            else workflow.submit(c,"manual",new Level2ReviewRequestParser().manual(manualBody(file)));
            wins.incrementAndGet();
        }catch(Level2IntakeException conflict){assertThat(conflict.status()).isEqualTo(409);}finally{SecurityContextHolder.clearContext();}});
        assertThat(wins.get()).isEqualTo(1);assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM inspection_report WHERE status='CONFIRMED'",Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM event_outbox",Integer.class)).isEqualTo(1);
    }
    @ParameterizedTest @ValueSource(strings={"AUTO_EMAIL","OPERATOR_MANUAL"})
    void outboxFailureRollsBackAllWritesAndRetryWorks(String source) throws Exception {
        String c=commission("REQUESTED",null),file=Level2Fixtures.uuid();String r=source.equals("AUTO_EMAIL")?ingest("email"):null;
        if(r==null)prepareManual(c,file);directActor("OPERATOR");
        OutboxWriter target=org.springframework.test.util.AopTestUtils.getUltimateTargetObject(outbox);
        doAnswer(call -> {call.callRealMethod();throw new IllegalStateException("outbox failure");}).when(target).append(any());
        Runnable action=() -> {if(r==null)workflow.submit(c,"confirm",new Level2ReviewRequestParser().manual(manualBody(file)));
            else workflow.review(r,"confirm",new Level2ReviewRequestParser().review(review("APPROVE",c)));};
        assertThatThrownBy(action::run).hasMessageContaining("outbox failure");
        assertThat(jdbc.queryForObject("SELECT status FROM level2_inspection_commission WHERE commission_id=?",String.class,c)).isEqualTo("REQUESTED");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM inspection_report WHERE status='CONFIRMED' OR report_hash IS NOT NULL",Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM event_outbox",Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM level2_intake_idempotency WHERE idempotency_key='confirm'",Integer.class)).isZero();
        if(r==null)assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM inspection_report",Integer.class)).isZero();
        doCallRealMethod().when(target).append(any());action.run();action.run();
        String confirmed=jdbc.queryForObject("SELECT report_id FROM inspection_report WHERE status='CONFIRMED'",String.class);assertConfirmed(confirmed,"Signed Org");
        assertThat(jdbc.queryForObject("SELECT ingestion_source FROM inspection_report WHERE report_id=?",String.class,confirmed)).isEqualTo(source);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM event_outbox",Integer.class)).isEqualTo(1);
    }
    private String manualBody(String file){return "{\"fileId\":\""+file+"\",\"normalizedResult\":"+RESULT+"}";}
    private void prepareManual(String c,String file) throws Exception {
        when(files.storeOnBehalfOf(any(),any(),any(),anyLong(),any())).thenReturn(new StoredFile(file,"PROCESSING"));
        mvc.perform(upload(c,new byte[]{1,2,3})).andExpect(status().isAccepted());
    }
    private void assertConfirmed(String report,String org) throws Exception {
        var row=jdbc.queryForMap("SELECT * FROM inspection_report WHERE report_id=?",report);
        var envelope=json.readTree(jdbc.queryForObject("SELECT envelope FROM event_outbox WHERE aggregate_id=? AND event_type='inspection.report_confirmed'",String.class,report));
        var payload=envelope.path("payload");
        assertThat(row).containsEntry("status","CONFIRMED").containsEntry("external_org",org);
        assertThat(payload.path("confirmedByOperatorId").asText()).isEqualTo(row.get("confirmed_by_operator_id"));
        assertThat(payload.has("inspectorId")).isFalse();assertThat(payload.path("tier").asText()).isEqualTo("LEVEL_2");
        assertThat(json.readTree(row.get("normalized_result").toString())).isEqualTo(payload.path("normalizedResult"));
        assertThat(((java.sql.Timestamp)row.get("confirmed_at")).toInstant()).isEqualTo(Instant.parse(payload.path("confirmedAt").asText()));
        assertThat(payload.path("confirmedAt").asText()).matches(".*\\.[0-9]{6}Z");
        var hashes=new com.agricontract.inspection.domain.service.InspectionHashes(new com.agricontract.inspection.infrastructure.hashing.JcsCanonicalizer());
        var result=new com.agricontract.inspection.infrastructure.web.InspectionReportSubmissionParser().parseResult(payload.path("normalizedResult"));
        assertThat(hashes.calculateResultHash(result)).isEqualTo(payload.path("resultHash").asText()).isEqualTo(row.get("result_hash"));
        assertThat(hashes.calculateReportHash(new com.agricontract.inspection.domain.model.ReportCommitment(report,payload.path("contractId").asText(),payload.path("milestoneId").asText(),
                com.agricontract.inspection.domain.model.InspectionTier.LEVEL_2,payload.path("reportFileHash").asText(),payload.path("resultHash").asText(),payload.path("confirmedAt").asText(),
                new com.agricontract.inspection.domain.model.ReportCommitment.ExternalIdentity(org,payload.path("confirmedByOperatorId").asText()))))
                .isEqualTo(payload.path("reportHash").asText()).isEqualTo(row.get("report_hash"));
        var root=new ObjectMapper(new YAMLFactory()).readTree(Path.of(System.getProperty("contracts.directory"),"events","golden-flow-events.yaml").toFile());
        var spec=(ObjectNode)root.path("$defs").path("inspectionReportConfirmed").path("allOf").get(1).path("properties").path("payload").deepCopy();spec.set("$defs",root.path("$defs"));
        assertThat(JsonSchemaFactory.getInstance(SpecVersion.VersionFlag.V202012).getSchema(spec,SchemaValidatorsConfig.builder().formatAssertionsEnabled(true).build()).validate(payload)).isEmpty();
    }
    private void schema(JsonNode response,String name) throws Exception {
        var root=(ObjectNode)new ObjectMapper(new YAMLFactory()).readTree(Path.of(System.getProperty("contracts.directory"),"events","supplementary-services-api.yaml").toFile());root.retain("components");root.put("$ref","#/components/schemas/"+name);
        assertThat(JsonSchemaFactory.getInstance(SpecVersion.VersionFlag.V202012).getSchema(root,SchemaValidatorsConfig.builder().formatAssertionsEnabled(true).build()).validate(response)).as(name).isEmpty();
    }
}

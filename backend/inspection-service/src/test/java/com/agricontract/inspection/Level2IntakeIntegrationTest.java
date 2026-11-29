package com.agricontract.inspection;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static com.agricontract.inspection.Level2IntakeFixtures.*;
import com.agricontract.inspection.application.exception.Level2IntakeException;
import com.agricontract.inspection.application.port.*;
import com.agricontract.inspection.application.usecase.ReviewLevel2Reports;
import com.agricontract.inspection.infrastructure.config.Level2IntakeConfiguration;
import com.agricontract.inspection.infrastructure.files.*;
import com.agricontract.inspection.infrastructure.messaging.Level2FileEventsConsumer;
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
    @Autowired Level2IntakeFiles fileAdapter; @Autowired FileAttachmentRecovery attachments; @Autowired Level2Operator operator;
    @MockBean FileServiceClient files;
    private final ObjectMapper json = new ObjectMapper();
    private static final String BASE="/api/v1/admin/inspections/level2",ACTOR=Level2Fixtures.uuid();
    @BeforeEach void reset() {
        for(String table:List.of("level2_email_notice","level2_manual_report_file","level2_file_receipt","inspection_report",
                "level2_inspection_commission","level2_intake_idempotency","event_outbox")) jdbc.update("DELETE FROM "+table);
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
        return jdbc.queryForObject("SELECT report_id FROM inspection_report WHERE report_file_id=?",String.class,file);
    }
    private void directActor(String role) {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(ACTOR,"",List.of(new SimpleGrantedAuthority("ROLE_"+role))));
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
    @Test void reassociationIsRejectedBeforeDependenciesAndReviewFailsClosed() throws Exception {
        String auto=commission("CASE_ID_CONFIRMED","R-1"),other=commission("REQUESTED",null),r=ingest("R-1");
        mvc.perform(command("/reports/"+r+"/review",review("APPROVE",other),"mismatch")).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("COMMISSION_MISMATCH"));
        mvc.perform(command("/reports/"+r+"/review",review("APPROVE",Level2Fixtures.uuid()),"unknown-mismatch")).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("COMMISSION_MISMATCH"));
        for(String decision:List.of("APPROVE","REJECT"))mvc.perform(command("/reports/"+r+"/review",review(decision,auto),decision)).andExpect(status().isServiceUnavailable());
        assertThat(jdbc.queryForMap("SELECT status,commission_id,report_hash,normalized_result FROM inspection_report"))
                .containsEntry("status","PENDING_REVIEW").containsEntry("commission_id",auto).containsEntry("report_hash",null).containsEntry("normalized_result",null);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM event_outbox",Integer.class)).isZero();assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM level2_intake_idempotency",Integer.class)).isZero();
    }
    private ReviewLevel2Reports localReview() {
        return new ReviewLevel2Reports(store,transactions,operator,c -> {},() -> {throw new Level2IntakeException(503,"DEPENDENCY_UNAVAILABLE");},fileAdapter,Clock.systemUTC());
    }
    @Test void verifiedContextAllowsTerminalRejectionButHashGateStillBlocksApproval() {
        String c=commission("REQUESTED",null),r=ingest("unmatched");directActor("OPERATOR");
        assertThatThrownBy(() -> localReview().review(r,"approve",new Level2ReviewRequestParser().review(review("APPROVE",c)))).hasMessage("DEPENDENCY_UNAVAILABLE");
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
            return new ReportFileStore.StoredFile(file,"PROCESSING");
        });
        for(int i=0;i<2;i++) {var response=mvc.perform(upload(c,new byte[]{1,2,3})).andExpect(status().isAccepted()).andReturn();schema(json.readTree(response.getResponse().getContentAsString()),"StoredFileAccepted");}
        verify(files,times(1)).storeOnBehalfOf(any(),any(),any(),anyLong(),any());
        mvc.perform(upload(c,new byte[]{4,5,6})).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_REUSED"));
        String body="{\"fileId\":\""+file+"\",\"normalizedResult\":"+RESULT+"}";
        mvc.perform(command("/commissions/"+c+"/manual-reports",body,"submit")).andExpect(status().isServiceUnavailable());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM inspection_report",Integer.class)).isZero();
        when(files.getReady(file)).thenReturn(new byte[]{9});mvc.perform(command("/commissions/"+c+"/manual-reports",body,"submit"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("REPORT_FILE_NOT_UPLOADED"));
    }
    private MockHttpServletRequestBuilder upload(String c,byte[] bytes) {return auth(post(BASE+"/commissions/"+c+"/manual-report-files"),"OPERATOR")
            .header("Idempotency-Key","upload").header("Content-Length","3").contentType("application/pdf").content(bytes);}
    @Test void unavailableManualStorageRollsBackAndUnknownOrNotReadyFilesCannotSubmit() throws Exception {
        String c=commission("REQUESTED",null),file=Level2Fixtures.uuid();
        when(files.storeOnBehalfOf(any(),any(),any(),anyLong(),any())).thenThrow(new FileServiceClient.Unavailable("offline"));
        mvc.perform(upload(c,new byte[]{1,2,3})).andExpect(status().isServiceUnavailable());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM level2_intake_idempotency",Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM level2_manual_report_file",Integer.class)).isZero();
        String body="{\"fileId\":\""+file+"\",\"normalizedResult\":"+RESULT+"}";
        mvc.perform(command("/commissions/"+c+"/manual-reports",body,"submit")).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("REPORT_FILE_NOT_UPLOADED"));
        doReturn(new ReportFileStore.StoredFile(file,"PROCESSING")).when(files).storeOnBehalfOf(any(),any(),any(),anyLong(),any());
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
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM inspection_report",Integer.class)).isEqualTo(1);verify(files,times(1)).getReady(file);
        String c=commission("REQUESTED",null),r=jdbc.queryForObject("SELECT report_id FROM inspection_report",String.class);
        var request=new Level2ReviewRequestParser().review(review("REJECT",c));var wins=new java.util.concurrent.atomic.AtomicInteger();
        race(() -> { directActor("OPERATOR");try {localReview().review(r,Level2Fixtures.uuid(),request);wins.incrementAndGet();}
            catch(Level2IntakeException conflict){assertThat(conflict.code()).isEqualTo("REPORT_STATE_CONFLICT");}finally{SecurityContextHolder.clearContext();} });
        assertThat(wins.get()).isEqualTo(1);assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM event_outbox",Integer.class)).isZero();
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
    private void schema(JsonNode response,String name) throws Exception {
        var root=(ObjectNode)new ObjectMapper(new YAMLFactory()).readTree(Path.of(System.getProperty("contracts.directory"),"events","supplementary-services-api.yaml").toFile());root.retain("components");root.put("$ref","#/components/schemas/"+name);
        assertThat(JsonSchemaFactory.getInstance(SpecVersion.VersionFlag.V202012).getSchema(root,SchemaValidatorsConfig.builder().formatAssertionsEnabled(true).build()).validate(response)).as(name).isEmpty();
    }
}

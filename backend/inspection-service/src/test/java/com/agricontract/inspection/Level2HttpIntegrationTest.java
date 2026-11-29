package com.agricontract.inspection;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import com.agricontract.inspection.infrastructure.client.InternalUserEligibilityClient;
import com.agricontract.inspection.infrastructure.files.FileServiceClient;
import com.agricontract.inspection.infrastructure.persistence.JdbcLevel2Commissions;
import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import com.networknt.schema.*;
import java.nio.file.Path;
import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.*;
import org.springframework.test.web.servlet.*;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.*;

@SpringBootTest(properties={"SERVICE_INTERNAL_SECRET=test-service-secret","GATEWAY_INTERNAL_SECRET=test-gateway-secret",
        "VIETNAM_HOLIDAYS=2026-01-01","spring.rabbitmq.listener.simple.auto-startup=false","management.health.rabbit.enabled=false",
        "inspection.assignment.scheduler-enabled=false","inspection.dlq-monitor.enabled=false"})
@AutoConfigureMockMvc @Testcontainers @DirtiesContext(classMode=DirtiesContext.ClassMode.AFTER_CLASS)
class Level2HttpIntegrationTest {
    @Container static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0.42");
    @DynamicPropertySource static void db(DynamicPropertyRegistry p) {
        p.add("spring.datasource.url",MYSQL::getJdbcUrl);p.add("spring.datasource.username",MYSQL::getUsername);p.add("spring.datasource.password",MYSQL::getPassword);
    }
    @Autowired MockMvc mvc; @Autowired JdbcTemplate jdbc;
    @MockBean InternalUserEligibilityClient users; @MockBean FileServiceClient files;
    private final ObjectMapper json = new ObjectMapper();
    private static final String ORGS="/api/v1/inspections/level2-organisations";
    private static final String ADMIN=Level2Fixtures.uuid();
    private static final String BODY="{\"name\":\" Signed Org \" ,\"requestEmail\":\"org@example.org\",\"certificateNumber\":\"cert-1\",\"lookupSource\":\"ILAC\",\"note\":\"checked\"}";
    @BeforeEach void reset() {
        jdbc.update("DELETE FROM level2_inspection_commission");jdbc.update("DELETE FROM level2_allowlist_idempotency");jdbc.update("DELETE FROM level2_inspector_allowlist");
    }
    private MockHttpServletRequestBuilder auth(MockHttpServletRequestBuilder request,String role,String actor) {
        return request.header("X-Gateway-Secret","test-gateway-secret").header("X-User-Role",role).header("X-User-Id",actor);
    }
    private JsonNode create() throws Exception {
        var result=mvc.perform(auth(post(ORGS),"ADMIN",ADMIN).header("Idempotency-Key","create").contentType("application/json").content(BODY))
                .andExpect(status().isCreated()).andReturn(); schema(result,"Level2Organisation"); return json.readTree(result.getResponse().getContentAsString());
    }
    @Test void adminCreatesUpdatesAndReplaysWithCaseInsensitiveUniqueness() throws Exception {
        var created=create(); assertThat(created.path("name").asText()).isEqualTo("Signed Org");
        mvc.perform(auth(post(ORGS),"ADMIN",ADMIN).header("Idempotency-Key","create").contentType("application/json").content(BODY))
                .andExpect(status().isCreated()).andExpect(content().json(created.toString()));
        mvc.perform(auth(post(ORGS),"ADMIN",ADMIN).header("Idempotency-Key","create").contentType("application/json").content(BODY.replace("cert-1","cert-2")))
                .andExpect(status().isConflict());
        mvc.perform(auth(post(ORGS),"ADMIN",ADMIN).header("Idempotency-Key","other").contentType("application/json").content(BODY.replace("Signed Org","signed org")))
                .andExpect(status().isConflict());
        String path=ORGS+"/"+created.path("organisationId").asText();
        var updated=mvc.perform(auth(patch(path),"ADMIN",ADMIN).header("Idempotency-Key","patch").contentType("application/json")
                .content("{\"active\":false,\"note\":null,\"requestEmail\":\"new@example.org\"}")).andExpect(status().isOk()).andReturn();schema(updated,"Level2Organisation");
        mvc.perform(auth(get(ORGS),"ADMIN",ADMIN)).andExpect(status().isOk()).andExpect(jsonPath("$[0].active").value(false))
                .andExpect(jsonPath("$[0].requestEmail").value("new@example.org"));
        mvc.perform(auth(get(ORGS),"BUYER",Level2Fixtures.uuid())).andExpect(content().json("[]"));
        mvc.perform(get("/internal/v1/inspections/level2-organisations/active").param("name","Signed Org").header("X-Internal-Secret","test-service-secret"))
                .andExpect(status().isNotFound());
        mvc.perform(auth(patch(path),"ADMIN",ADMIN).header("Idempotency-Key","bad").contentType("application/json").content("{\"name\":\"renamed\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(auth(patch(path),"ADMIN",ADMIN).header("Idempotency-Key","empty").contentType("application/json").content("{}"))
                .andExpect(status().isBadRequest());
    }
    @Test void publicListRedactsAndInternalLookupRequiresServiceSecret() throws Exception {
        create();
        var list=mvc.perform(auth(get(ORGS),"SELLER",Level2Fixtures.uuid())).andExpect(status().isOk()).andReturn();
        var item=json.readTree(list.getResponse().getContentAsString()).get(0);
        assertThat(item.path("requestEmail").isNull()).isTrue();assertThat(item.path("certificateNumber").isNull()).isTrue();
        assertThat(item.path("lookupSource").isNull()).isTrue();assertThat(item.path("note").isNull()).isTrue();
        String internal="/internal/v1/inspections/level2-organisations/active";
        mvc.perform(get(internal).param("name","Signed Org")).andExpect(status().isUnauthorized());
        mvc.perform(get(internal)).andExpect(status().isUnauthorized());
        mvc.perform(get(internal).param("name","Signed Org").header("X-Internal-Secret","test-service-secret","test-service-secret"))
                .andExpect(status().isUnauthorized());
        mvc.perform(auth(get(internal).param("name","Signed Org"),"ADMIN",ADMIN)).andExpect(status().isUnauthorized());
        mvc.perform(get(internal).param("name","Signed Org").header("X-Internal-Secret","wrong")).andExpect(status().isUnauthorized());
        mvc.perform(get(internal).param("name"," signed ORG ").header("X-Internal-Secret","test-service-secret"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.name").value("Signed Org")).andExpect(jsonPath("$.requestEmail").doesNotExist());
        mvc.perform(get(internal).param("name","Unknown").header("X-Internal-Secret","test-service-secret")).andExpect(status().isNotFound());
        mvc.perform(get(ORGS)).andExpect(status().isUnauthorized());
    }
    @ParameterizedTest @ValueSource(strings={"BUYER","SELLER","INSPECTOR","ARBITRATOR","OPERATOR"})
    void nonAdminCannotManageAllowlist(String role) throws Exception {
        mvc.perform(auth(post(ORGS),role,Level2Fixtures.uuid()).header("Idempotency-Key","create").contentType("application/json").content(BODY)).andExpect(status().isForbidden());
        mvc.perform(auth(patch(ORGS+"/"+Level2Fixtures.uuid()),role,Level2Fixtures.uuid()).header("Idempotency-Key","patch").contentType("application/json").content("{\"active\":false}"))
                .andExpect(status().isForbidden());
    }
    @ParameterizedTest @ValueSource(strings={"BOA_VIAS","IAF_CERTSEARCH","ILAC"})
    void acceptsOnlyFrozenAccreditationSources(String source) throws Exception {
        mvc.perform(auth(post(ORGS),"ADMIN",ADMIN).header("Idempotency-Key",source).contentType("application/json").content(BODY.replace("ILAC",source)))
                .andExpect(status().isCreated());
    }
    @ParameterizedTest @ValueSource(strings={"{\"name\":\"x\"}",
            "{\"name\":\"x\",\"requestEmail\":\"wrong\",\"certificateNumber\":\"cert\",\"lookupSource\":\"ILAC\"}",
            "{\"name\":\"x\",\"requestEmail\":\"org@example.org\",\"certificateNumber\":\"cert\",\"lookupSource\":\"OTHER\"}",
            "{\"name\":\"x\",\"requestEmail\":\"org@example.org\",\"certificateNumber\":\"cert\",\"lookupSource\":\"ILAC\",\"orgVerificationType\":\"HARDCODED_MAJOR\"}"})
    void invalidOrLegacyOrganisationInputIsRejected(String body) throws Exception {
        mvc.perform(auth(post(ORGS),"ADMIN",ADMIN).header("Idempotency-Key","invalid").contentType("application/json").content(body))
                .andExpect(status().isBadRequest());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM level2_inspector_allowlist",Integer.class)).isZero();
    }
    @Test void malformedOrganisationEmailCannotReachCommissioning() throws Exception {
        mvc.perform(auth(post(ORGS),"ADMIN",ADMIN).header("Idempotency-Key","invalid-email")
                .contentType("application/json").content(BODY.replace("org@example.org","org<@example.org")))
                .andExpect(status().isBadRequest());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM level2_inspector_allowlist",Integer.class)).isZero();
    }
    @Test void partiesAndStaffHaveExactCommissionVisibilityAndOperatorListing() throws Exception {
        var c=Level2Fixtures.commission();new JdbcLevel2Commissions(jdbc).insertIfAbsent(c);var r=c.request();
        String path="/api/v1/inspections/"+r.contractId()+"/milestones/"+r.milestoneId()+"/level2";
        for(var party:Map.of("BUYER",r.buyerId(),"SELLER",r.sellerId(),"ARBITRATOR",Level2Fixtures.uuid(),"OPERATOR",Level2Fixtures.uuid()).entrySet()) {
            var result=mvc.perform(auth(get(path),party.getKey(),party.getValue())).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("REQUESTED")).andReturn();
            schema(result,"Level2InspectionStatus");
        }
        for(String role:List.of("BUYER","SELLER","ADMIN","INSPECTOR")) mvc.perform(auth(get(path),role,Level2Fixtures.uuid())).andExpect(status().isForbidden());
        String listing="/api/v1/admin/inspections/level2/commissions";
        for(String role:List.of("BUYER","SELLER","ADMIN","INSPECTOR","ARBITRATOR")) mvc.perform(auth(get(listing),role,Level2Fixtures.uuid())).andExpect(status().isForbidden());
        var result=mvc.perform(auth(get(listing).param("status","REQUESTED"),"OPERATOR",Level2Fixtures.uuid())).andExpect(status().isOk()).andReturn();
        validate(json.readTree(result.getResponse().getContentAsString()).get(0),"Level2Commission");
        mvc.perform(auth(get(listing).param("status","INVALID"),"OPERATOR",Level2Fixtures.uuid())).andExpect(status().isBadRequest());
        mvc.perform(auth(get(path.replace(r.milestoneId(),Level2Fixtures.uuid())),"OPERATOR",Level2Fixtures.uuid())).andExpect(status().isNotFound());
    }
    private void schema(MvcResult result,String name) throws Exception { validate(json.readTree(result.getResponse().getContentAsString()),name); }
    private void validate(JsonNode response,String name) throws Exception {
        var root=(ObjectNode)new ObjectMapper(new YAMLFactory()).readTree(Path.of(System.getProperty("contracts.directory"),"events","supplementary-services-api.yaml").toFile());
        root.retain("components");
        root.put("$ref","#/components/schemas/"+name);
        var schema=JsonSchemaFactory.getInstance(SpecVersion.VersionFlag.V202012).getSchema(root,SchemaValidatorsConfig.builder().formatAssertionsEnabled(true).build());
        assertThat(schema.validate(response)).as(name).isEmpty();
    }
}

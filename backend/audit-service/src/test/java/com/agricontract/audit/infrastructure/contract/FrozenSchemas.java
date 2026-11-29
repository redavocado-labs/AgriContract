package com.agricontract.audit.infrastructure.contract;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import com.networknt.schema.JsonSchemaFactory;
import com.networknt.schema.SchemaValidatorsConfig;
import com.networknt.schema.SpecVersion;

import java.io.IOException;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

public final class FrozenSchemas {

    private static final ObjectMapper YAML = new ObjectMapper(new YAMLFactory());
    private static final JsonSchemaFactory FACTORY = JsonSchemaFactory.getInstance(SpecVersion.VersionFlag.V202012);
    private static final SchemaValidatorsConfig CONFIG =
            SchemaValidatorsConfig.builder().formatAssertionsEnabled(true).build();

    private FrozenSchemas() {
    }

    public static void assertNotification(JsonNode instance) throws IOException {
        assertSchema(read("events/notification-commands.yaml"), instance);
    }

    public static void assertApiSchema(String component, JsonNode instance) throws IOException {
        ObjectNode api = read("openapi/golden-flow-api.yaml");
        api.put("$ref", "#/components/schemas/" + component);
        assertSchema(api, instance);
    }

    private static void assertSchema(ObjectNode schema, JsonNode instance) {
        assertThat(FACTORY.getSchema(schema, CONFIG).validate(instance)).isEmpty();
    }

    private static ObjectNode read(String file) throws IOException {
        return (ObjectNode) YAML.readTree(Path.of(System.getProperty("contracts.directory"), file).toFile());
    }
}

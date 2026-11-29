package com.agricontract.gateway.contract;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import com.networknt.schema.JsonSchemaFactory;
import com.networknt.schema.SchemaValidatorsConfig;
import com.networknt.schema.SpecVersion;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Checks a gateway error body against ErrorEnvelope of the frozen golden-flow-api.yaml, never a copy (#663). */
public final class FrozenErrorEnvelope {

    private static final ObjectMapper YAML = new ObjectMapper(new YAMLFactory());
    private static final JsonSchemaFactory FACTORY = JsonSchemaFactory.getInstance(SpecVersion.VersionFlag.V202012);
    private static final SchemaValidatorsConfig CONFIG =
            SchemaValidatorsConfig.builder().formatAssertionsEnabled(true).build();

    private FrozenErrorEnvelope() {
    }

    public static void assertValid(JsonNode body) {
        try {
            ObjectNode api = (ObjectNode) YAML.readTree(Path.of(System.getProperty("contracts.directory"),
                    "openapi/golden-flow-api.yaml").toFile());
            ObjectNode schema = YAML.createObjectNode();
            schema.set("components", api.get("components"));
            schema.put("$ref", "#/components/schemas/ErrorEnvelope");
            assertThat(FACTORY.getSchema(schema, CONFIG).validate(body)).as("ErrorEnvelope").isEmpty();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}

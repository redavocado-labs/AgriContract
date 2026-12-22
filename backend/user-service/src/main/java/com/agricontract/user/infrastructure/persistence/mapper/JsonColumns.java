package com.agricontract.user.infrastructure.persistence.mapper;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;

import java.util.List;

// JSON columns of the organization tables: written and read only by these mappers.
final class JsonColumns {

    static final ObjectMapper JSON = JsonMapper.builder().findAndAddModules().build();

    private JsonColumns() {
    }

    static String write(Object value) {
        try {
            return JSON.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Cannot write JSON column", e);
        }
    }

    static <T> T read(String json, TypeReference<T> type) {
        try {
            return JSON.readValue(json, type);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Cannot read JSON column", e);
        }
    }

    static List<String> readStrings(String json) {
        return json == null ? List.of() : read(json, new TypeReference<List<String>>() { });
    }
}

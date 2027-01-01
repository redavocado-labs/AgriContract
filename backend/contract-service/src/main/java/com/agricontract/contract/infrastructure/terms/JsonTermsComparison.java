package com.agricontract.contract.infrastructure.terms;

import com.agricontract.contract.application.dto.ContractReadViews.TermsChange;
import com.agricontract.contract.application.port.TermsComparison;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;

/**
 * Compares two canonical terms value by value: one change per value that differs, named by its JSON Pointer
 * (RFC 6901). List items are compared by position. A value that is absent and one that is null both read as null.
 */
@Component
public class JsonTermsComparison implements TermsComparison {
    private static final ObjectMapper JSON = JsonMapper.builder()
            .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS).build();

    @Override
    public List<TermsChange> changes(String previousTerms, String revisedTerms) {
        List<TermsChange> changes = new ArrayList<>();
        compare("", read(previousTerms), read(revisedTerms), changes);
        return List.copyOf(changes);
    }

    private static void compare(String pointer, JsonNode from, JsonNode to, List<TermsChange> changes) {
        if (from.isArray() || to.isArray()) {
            for (int i = 0; i < Math.max(from.size(), to.size()); i++) {
                compare(pointer + "/" + i, from.path(i), to.path(i), changes);
            }
            return;
        }
        if (from.isObject() || to.isObject()) {
            TreeSet<String> names = new TreeSet<>();
            from.fieldNames().forEachRemaining(names::add);
            to.fieldNames().forEachRemaining(names::add);
            for (String name : names) {
                compare(pointer + "/" + name.replace("~", "~0").replace("/", "~1"), from.path(name), to.path(name),
                        changes);
            }
            return;
        }
        String before = text(from);
        String after = text(to);
        if (before == null ? after != null : !before.equals(after)) {
            changes.add(new TermsChange(pointer, before, after));
        }
    }

    private static String text(JsonNode value) {
        if (value.isMissingNode() || value.isNull()) {
            return null;
        }
        return value.isNumber() ? value.decimalValue().toPlainString() : value.asText();
    }

    private static JsonNode read(String terms) {
        try {
            return JSON.readTree(terms);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Stored contract terms are not valid JSON", e);
        }
    }
}

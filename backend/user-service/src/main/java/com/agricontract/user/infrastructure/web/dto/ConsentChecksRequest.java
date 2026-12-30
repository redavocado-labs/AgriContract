package com.agricontract.user.infrastructure.web.dto;

import com.agricontract.user.application.dto.ConsentCheckQuery;
import com.fasterxml.jackson.annotation.JsonAnySetter;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

// Body of checkConsentInternal: 1 to 50 checks.
public record ConsentChecksRequest(@NotNull @Size(min = 1, max = 50) List<@NotNull @Valid Check> checks) {

    public record Check(@NotNull ConsentCodeParam code, @NotNull ConsentScopeTypeParam scopeType,
                        @NotBlank @Size(max = 64) String scopeId) {

        public ConsentCheckQuery toQuery() {
            return new ConsentCheckQuery(code.toDomain(), scopeType.toDomain(), scopeId);
        }

        @JsonAnySetter
        void rejectUnknownProperty(String name, Object value) {
            throw new IllegalArgumentException("Unknown property: " + name);
        }
    }

    @JsonAnySetter
    void rejectUnknownProperty(String name, Object value) {
        throw new IllegalArgumentException("Unknown property: " + name);
    }
}

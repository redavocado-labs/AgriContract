package com.agricontract.user.infrastructure.web.dto;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

// Contract ConsentChangeRequest.
public record ConsentChangeRequest(@NotNull ConsentCodeParam code, @NotNull ConsentScopeTypeParam scopeType,
                                   @NotBlank @Size(max = 64) String scopeId, @NotNull Boolean granted,
                                   @NotBlank @Size(max = 20) String statementVersion,
                                   @NotNull @Pattern(regexp = "^[0-9a-f]{64}$") String presentedStatementHash) {
    @JsonAnySetter
    void rejectUnknownProperty(String name, Object value) {
        throw new IllegalArgumentException("Unknown property: " + name);
    }
}

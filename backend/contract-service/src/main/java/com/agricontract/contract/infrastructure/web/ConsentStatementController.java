package com.agricontract.contract.infrastructure.web;

import com.agricontract.contract.application.usecase.ListActiveConsentStatementsUseCase;
import com.agricontract.contract.application.usecase.ListActiveConsentStatementsUseCase.ActiveStatement;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/** listActiveActionConsentStatements (#849): the same sentences for everyone, no contract data in them. */
@RestController
@RequiredArgsConstructor
public class ConsentStatementController {

    private final ListActiveConsentStatementsUseCase statements;

    @GetMapping("/api/v1/contracts/consent-statements")
    public List<Response> listActiveActionConsentStatements(@RequestParam(required = false) String action,
                                                           Authentication caller) {
        return statements.execute(action, roles(caller)).stream().map(Response::from).toList();
    }

    private static Set<String> roles(Authentication caller) {
        return caller.getAuthorities().stream().map(a -> a.getAuthority().replaceFirst("^ROLE_", ""))
                .collect(Collectors.toSet());
    }

    public record Response(String code, String actionType, String role, String statementVersion, String text,
                           String templateHash) {
        static Response from(ActiveStatement s) {
            return new Response(s.statement().statementCode(), s.actionType(), s.role(),
                    s.statement().statementVersion(), s.statement().text(), s.statement().statementHash());
        }
    }
}

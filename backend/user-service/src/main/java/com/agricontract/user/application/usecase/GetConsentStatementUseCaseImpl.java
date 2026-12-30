package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.ConsentStatementResponse;
import com.agricontract.user.application.port.ConsentStatements;
import com.agricontract.user.domain.exception.ConsentNotFoundException;
import com.agricontract.user.domain.model.vo.ConsentCode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Arrays;

/** getConsentStatement (design §12): the wording in force. Public, so an unknown code is a plain 404. */
@Service
@RequiredArgsConstructor
public class GetConsentStatementUseCaseImpl implements GetConsentStatementUseCase {

    private final ConsentStatements statements;

    @Override
    public ConsentStatementResponse execute(String code) {
        return Arrays.stream(ConsentCode.values()).filter(known -> known.name().equals(code)).findFirst()
                .map(known -> ConsentStatementResponse.from(statements.active(known)))
                .orElseThrow(() -> ConsentNotFoundException.statement(code));
    }
}

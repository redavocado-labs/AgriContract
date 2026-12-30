package com.agricontract.user.application.dto;

import com.agricontract.user.domain.model.ConsentStatement;
import com.agricontract.user.domain.model.vo.ConsentCode;
import com.agricontract.user.domain.model.vo.ConsentScopeType;

public record ConsentStatementResponse(ConsentCode code, ConsentScopeType scopeType, String statementVersion,
                                       String statementHash, String text, String documentUrl) {

    public static ConsentStatementResponse from(ConsentStatement statement) {
        return new ConsentStatementResponse(statement.code(), statement.code().scopeType(),
                statement.statementVersion(), statement.statementHash(), statement.text(), statement.documentUrl());
    }
}

package com.agricontract.user.domain.model;

import com.agricontract.user.domain.model.vo.ConsentCode;

/**
 * The wording of a toggleable consent. statementHash is the SHA-256 of exactly the text shown, computed here; a changed
 * word is a new version, never an edit.
 */
public record ConsentStatement(ConsentCode code, String statementVersion, String statementHash, String text,
                               String documentUrl) {
}

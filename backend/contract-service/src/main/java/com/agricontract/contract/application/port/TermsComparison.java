package com.agricontract.contract.application.port;

import com.agricontract.contract.application.dto.ContractReadViews.TermsChange;

import java.util.List;

/** What differs between two canonical terms, field by field. */
public interface TermsComparison {
    List<TermsChange> changes(String previousTerms, String revisedTerms);
}

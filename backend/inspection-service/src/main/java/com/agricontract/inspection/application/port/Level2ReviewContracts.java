package com.agricontract.inspection.application.port;

/** Authenticated OPERATOR boundary. D124 requires no remote review context. */
public interface Level2ReviewContracts {
    interface Operator { String requireOperator(); }
}

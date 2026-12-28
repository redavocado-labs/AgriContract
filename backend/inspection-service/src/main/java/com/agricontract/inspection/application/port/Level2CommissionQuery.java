package com.agricontract.inspection.application.port;

import com.agricontract.inspection.application.dto.Level2Operations.CommissionDetails;
import java.util.List;
import java.util.Optional;

public interface Level2CommissionQuery {
    Optional<CommissionDetails> latest(String contractId, String milestoneId);
    List<CommissionDetails> list(String status, String q);
}

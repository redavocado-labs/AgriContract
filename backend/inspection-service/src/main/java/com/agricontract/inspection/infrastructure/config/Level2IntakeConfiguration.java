package com.agricontract.inspection.infrastructure.config;

import com.agricontract.inspection.application.exception.Level2IntakeException;
import com.agricontract.inspection.application.port.*;
import com.agricontract.inspection.application.usecase.*;
import com.agricontract.inspection.infrastructure.files.Level2IntakeFiles;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods=false)
public class Level2IntakeConfiguration {
    @Bean Level2ReportIntake level2ReportIntake(Level2IntakeStore store, Level2IntakeFiles files, TransactionRunner transactions) {
        return new Level2ReportIntake(store, files, transactions);
    }
    @Bean Level2ReviewContracts.CurrentContext level2CurrentReviewContext() {
        // No approved current milestone/signed-organisation internal operation exists in this baseline.
        // The #266 command is a historical snapshot, not authority for the current review state.
        return commission -> { throw new Level2IntakeException(503, "DEPENDENCY_UNAVAILABLE"); };
    }
    @Bean Level2ReviewContracts.HashComposition level2HashComposition() {
        // golden-flow-events.yaml: "LEVEL_2 composition not yet defined". See LEVEL2-INTEGRATION.md.
        return () -> { throw new Level2IntakeException(503, "DEPENDENCY_UNAVAILABLE"); };
    }
    @Bean ReviewLevel2Reports reviewLevel2Reports(Level2IntakeStore store, TransactionRunner transactions,
            Level2ReviewContracts.Operator actor, Level2ReviewContracts.CurrentContext context,
            Level2ReviewContracts.HashComposition hashes, Level2IntakeFiles files, Clock clock) {
        return new ReviewLevel2Reports(store, transactions, actor, context, hashes, files, clock);
    }
}

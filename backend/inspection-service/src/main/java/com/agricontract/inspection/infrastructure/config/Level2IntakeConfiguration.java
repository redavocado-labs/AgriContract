package com.agricontract.inspection.infrastructure.config;

import com.agricontract.inspection.application.port.*;
import com.agricontract.inspection.application.usecase.*;
import com.agricontract.inspection.infrastructure.files.Level2IntakeFiles;
import com.agricontract.inspection.domain.repository.AssignmentLifecycleRepository;
import com.agricontract.inspection.domain.service.InspectionCanonicalizer;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods=false)
public class Level2IntakeConfiguration {
    @Bean Level2ReportIntake level2ReportIntake(Level2IntakeStore store, Level2IntakeFiles files, TransactionRunner transactions) {
        return new Level2ReportIntake(store, files, transactions);
    }
    @Bean ReviewLevel2Reports reviewLevel2Reports(Level2IntakeStore store, TransactionRunner transactions,
            Level2ReviewContracts.Operator actor, AssignmentLifecycleRepository milestones,
            InspectionCanonicalizer canonicalizer, Level2IntakeFiles files, Clock clock) {
        return new ReviewLevel2Reports(store, transactions, actor, milestones, canonicalizer, files, clock);
    }
}

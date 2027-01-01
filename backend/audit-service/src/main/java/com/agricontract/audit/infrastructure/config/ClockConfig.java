package com.agricontract.audit.infrastructure.config;

import com.agricontract.audit.application.dto.DocumentSigningCertificate;
import com.agricontract.audit.application.port.AuditNotificationPublisher;
import com.agricontract.audit.application.port.TransactionRunner;
import com.agricontract.audit.application.usecase.IngestAuditEventUseCase;
import com.agricontract.audit.application.usecase.IngestAuditEventUseCaseImpl;
import com.agricontract.audit.application.usecase.ReadAuditTrailUseCase;
import com.agricontract.audit.application.usecase.ReadContractAuditRecordsUseCase;
import com.agricontract.audit.application.usecase.RunScheduledChainVerificationUseCase;
import com.agricontract.audit.application.usecase.VerifyAuditChainUseCase;
import com.agricontract.audit.application.usecase.VerifyAuditChainUseCaseImpl;
import com.agricontract.audit.domain.repository.AuditRecordRepository;
import com.agricontract.eventing.deadletter.DeadLetters;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;
import java.util.UUID;

/** Clock and use case wiring: the application layer carries no Spring annotation. */
@Configuration
public class ClockConfig {

    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    IngestAuditEventUseCase ingestAuditEventUseCase(AuditRecordRepository records, TransactionRunner transactions,
                                                    Clock clock, DeadLetters deadLetters) {
        return new IngestAuditEventUseCaseImpl(records, transactions, clock,
                (userId, lockEventId) -> deadLetters.cancelProposalsOf(userId, UUID.fromString(lockEventId)));
    }

    @Bean
    VerifyAuditChainUseCase verifyAuditChainUseCase(AuditRecordRepository records) {
        return new VerifyAuditChainUseCaseImpl(records);
    }

    @Bean
    ReadAuditTrailUseCase readAuditTrailUseCase(AuditRecordRepository records, VerifyAuditChainUseCase verify,
                                                TransactionRunner transactions, Clock clock) {
        return new ReadAuditTrailUseCase(records, verify, transactions, clock);
    }

    @Bean
    ReadContractAuditRecordsUseCase readContractAuditRecordsUseCase(AuditRecordRepository records) {
        return new ReadContractAuditRecordsUseCase(records);
    }

    @Bean
    RunScheduledChainVerificationUseCase runScheduledChainVerificationUseCase(VerifyAuditChainUseCase verify,
            AuditRecordRepository records, TransactionRunner transactions, AuditNotificationPublisher notifications,
            DocumentSigningCertificate signingCertificate) {
        return new RunScheduledChainVerificationUseCase(verify, records, transactions, notifications,
                signingCertificate);
    }
}

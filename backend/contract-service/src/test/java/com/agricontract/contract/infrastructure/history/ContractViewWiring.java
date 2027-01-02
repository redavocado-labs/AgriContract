package com.agricontract.contract.infrastructure.history;

import com.agricontract.contract.application.port.ListingPort;
import com.agricontract.contract.application.service.ContractCompletion;
import com.agricontract.contract.application.service.ContractViews;
import com.agricontract.contract.application.service.DisputeExitStep;
import com.agricontract.contract.application.service.Level15Inspections;
import com.agricontract.contract.application.service.MilestoneContestStep;
import com.agricontract.contract.application.service.MilestoneGuides;
import com.agricontract.contract.application.service.MilestoneSummaries;
import com.agricontract.contract.application.usecase.GetContractUseCase;
import com.agricontract.contract.infrastructure.config.MilestoneDeliveryConfiguration;
import com.agricontract.contract.infrastructure.persistence.activation.JdbcActivationCancelRequestRepository;
import com.agricontract.contract.infrastructure.persistence.activation.JdbcActivationRecoveryRepository;
import com.agricontract.contract.infrastructure.persistence.breach.JdbcBreachCaseRepository;
import com.agricontract.contract.infrastructure.persistence.dispute.JdbcSettlementProposalRepository;
import com.agricontract.contract.infrastructure.persistence.forcemajeure.JdbcForceMajeureClaimRepository;
import com.agricontract.contract.infrastructure.persistence.history.JdbcContractMomentRepository;
import com.agricontract.contract.infrastructure.persistence.inspection.JdbcInspectionReportRepository;
import com.agricontract.contract.infrastructure.persistence.inspection.JdbcLevel15AssignmentRepository;
import com.agricontract.contract.infrastructure.persistence.inspection.JdbcLevel15RequestRepository;
import com.agricontract.contract.infrastructure.persistence.milestone.JdbcFundingCureRepository;
import com.agricontract.contract.infrastructure.persistence.milestone.JdbcMilestoneRepository;
import com.agricontract.contract.infrastructure.persistence.remedy.JdbcRemedyDecisionRepository;
import com.agricontract.contract.infrastructure.persistence.replacement.JdbcReplacementProposalRepository;
import com.agricontract.contract.infrastructure.persistence.signature.JdbcSignatureRepository;
import com.agricontract.contract.infrastructure.persistence.termination.JdbcContractTerminationRepository;
import com.agricontract.contract.infrastructure.persistence.termination.JdbcMutualTerminationProposalRepository;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;

import static org.mockito.Mockito.mock;

/** Everything getContract reads, for the integration tests that import their beans one by one. */
@TestConfiguration
@Import({GetContractUseCase.class, ContractViews.class, MilestoneGuides.class, MilestoneSummaries.class,
        ContractCompletion.class, Level15Inspections.class, DisputeExitStep.class, MilestoneContestStep.class,
        MilestoneDeliveryConfiguration.class, JdbcSignatureRepository.class, JdbcMilestoneRepository.class,
        JdbcFundingCureRepository.class, JdbcBreachCaseRepository.class, JdbcForceMajeureClaimRepository.class,
        JdbcRemedyDecisionRepository.class, JdbcSettlementProposalRepository.class,
        JdbcInspectionReportRepository.class, JdbcLevel15RequestRepository.class,
        JdbcLevel15AssignmentRepository.class, JdbcContractMomentRepository.class,
        JdbcActivationRecoveryRepository.class, JdbcActivationCancelRequestRepository.class,
        JdbcContractTerminationRepository.class, JdbcMutualTerminationProposalRepository.class,
        JdbcReplacementProposalRepository.class})
public class ContractViewWiring {
    @Bean
    ListingPort listingPort() {
        return mock(ListingPort.class);
    }
}

package com.agricontract.contract;

import com.agricontract.contract.application.service.ReservationCompensation;
import com.agricontract.contract.application.service.SignerEligibility;
import com.agricontract.contract.application.usecase.RecordDepositLockFailureUseCase;
import com.agricontract.arch.LayerRules;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import org.springframework.security.core.Authentication;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

@AnalyzeClasses(packages = "com.agricontract.contract", importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {
    @ArchTest
    static final ArchRule layers = LayerRules.forService("com.agricontract.contract",
            // known: retry policy is supplied through @Value. See #537.
            ReservationCompensation.class,
            // known: signing authentication age is supplied through @Value. See #537.
            SignerEligibility.class,
            // known: one-sided cancellation window is supplied through @Value. See #537.
            RecordDepositLockFailureUseCase.class);

    @ArchTest
    static final ArchRule sharedKernel =
            LayerRules.sharedKernelMustNotDependOnInfrastructure("com.agricontract.contract", "common");

    @ArchTest
    static final ArchRule inboundAdapters = LayerRules.inboundAdaptersCallUseCasesOnly("com.agricontract.contract");

    /** #873: a job or controller goes through a use case, never straight to a helper service. */
    @ArchTest
    static final ArchRule inboundAdaptersSkipApplicationServices = noClasses()
            .that().resideInAnyPackage("com.agricontract.contract.infrastructure.web..",
                    "com.agricontract.contract.infrastructure.messaging..")
            .should().dependOnClassesThat().resideInAPackage("com.agricontract.contract.application.service..");

    /** #873: only CallerRoles reads the authorities; what a role may do is decided in application. */
    @ArchTest
    static final ArchRule controllersDoNotDecideRoles = noClasses()
            .that().resideInAPackage("com.agricontract.contract.infrastructure.web..")
            .and().doNotHaveSimpleName("CallerRoles")
            .should().callMethod(Authentication.class, "getAuthorities");
}

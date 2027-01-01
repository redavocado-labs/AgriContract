package com.agricontract.arch;

import static org.assertj.core.api.Assertions.assertThat;

import com.agricontract.archfixture.infrastructure.PortAdapter;
import com.agricontract.archfixture.infrastructure.UseCaseJob;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.lang.EvaluationResult;
import org.junit.jupiter.api.Test;

class LayerRulesTest {
    private static final String ROOT = "com.agricontract.archfixture";
    private final JavaClasses classes = new ClassFileImporter().importPackages(ROOT, "com.agricontract.eventing");

    @Test
    void applicationLayerMustNotUseTheSharedEventingLibrary() {
        EvaluationResult result = LayerRules.forService(ROOT).evaluate(classes);

        assertThat(result.hasViolation()).isTrue();
        assertThat(result.getFailureReport().getDetails())
                .anyMatch(line -> line.contains("TakesEnvelope") && line.contains("com.agricontract.eventing.FakeEnvelope"))
                .noneMatch(line -> line.contains(PortAdapter.class.getSimpleName()));
    }

    @Test
    void inboundAdaptersMustNotInjectPortsButOutboundAdaptersMay() {
        EvaluationResult result = LayerRules.inboundAdaptersCallUseCasesOnly(ROOT).evaluate(classes);

        assertThat(result.getFailureReport().getDetails())
                .isNotEmpty()
                .allMatch(line -> line.contains("PortInjectingJob"))
                .noneMatch(line -> line.contains(UseCaseJob.class.getSimpleName()))
                .noneMatch(line -> line.contains(PortAdapter.class.getSimpleName()));
    }

    @Test
    void codeThatHopsThreadsIsRefused_becauseTheCorrelationIdStaysBehind() {
        EvaluationResult result = LayerRules.staysOnItsThread(ROOT).evaluate(classes);

        assertThat(result.getFailureReport().getDetails())
                .allMatch(line -> line.contains("ThreadHopper"))
                .anyMatch(line -> line.contains("annotated") && line.contains("@Async"))
                .anyMatch(line -> line.contains("runAsync"))
                .anyMatch(line -> line.contains("newFixedThreadPool"))
                .anyMatch(line -> line.contains("submit"))
                .anyMatch(line -> line.contains("java.lang.Thread"))
                .anyMatch(line -> line.contains("parallelStream"));
        assertThat(LayerRules.forService(ROOT).evaluate(classes).getFailureReport().getDetails())
                .as("every service gets the rule through forService").anyMatch(line -> line.contains("ThreadHopper"));
    }
}

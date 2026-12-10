package com.agricontract.arch;

import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAnyPackage;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.CompositeArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import com.tngtech.archunit.library.freeze.FreezingArchRule;
import com.tngtech.archunit.library.dependencies.SlicesRuleDefinition;
import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

public final class LayerRules {

    private static final String VALUE_ANNOTATION = "org.springframework.beans.factory.annotation.Value";
    private static final Set<String> ALLOWED_SPRING_STEREOTYPES = Set.of(
            "org.springframework.stereotype.Service", "org.springframework.stereotype.Component");
    private static final DescribedPredicate<JavaClass> SPRING_OR_TRANSACTION =
            resideInAnyPackage("org.springframework..", "jakarta.transaction..", "javax.transaction..");
    /** Shared messaging library (envelope, outbox, processed_event); infrastructure only (CLAUDE.md consumer pattern). */
    private static final String SHARED_EVENTING = "com.agricontract.eventing..";
    private static final Set<String> INBOUND_CLASS_ANNOTATIONS = Set.of(
            "org.springframework.web.bind.annotation.RestController", "org.springframework.stereotype.Controller",
            "org.springframework.amqp.rabbit.annotation.RabbitListener");
    private static final Set<String> INBOUND_METHOD_ANNOTATIONS = Set.of(
            "org.springframework.amqp.rabbit.annotation.RabbitListener",
            "org.springframework.amqp.rabbit.annotation.RabbitHandler",
            "org.springframework.scheduling.annotation.Scheduled");

    private LayerRules() {}

    public static ArchRule forService(String rootPackage, Class<?>... knownValueUsers) {
        String domain = rootPackage + ".domain..";
        String application = rootPackage + ".application..";
        String infrastructure = rootPackage + ".infrastructure..";
        Set<String> allowedValueUsers = Arrays.stream(knownValueUsers).map(Class::getName).collect(Collectors.toSet());

        return CompositeArchRule.of(noClasses().that().resideInAPackage(domain)
                        .should().dependOnClassesThat().resideInAnyPackage(application, infrastructure))
                .and(noClasses().that().resideInAPackage(application)
                        .should().dependOnClassesThat().resideInAPackage(infrastructure))
                .and(noClasses().that().resideInAPackage(domain)
                        .should().dependOnClassesThat(SPRING_OR_TRANSACTION))
                .and(noClasses().that().resideInAnyPackage(domain, application)
                        .should().dependOnClassesThat().resideInAPackage(SHARED_EVENTING)
                        .because("use cases take application.dto commands and reach messaging through their own ports;"
                                + " EventEnvelope, OutboxWriter and ProcessedEventStore stay in infrastructure"))
                .and(classes().that().resideInAPackage(application)
                        .should(useSpringStereotypesOnly(allowedValueUsers)));
    }

    /**
     * #874. A controller, Rabbit listener or scheduled job only calls use cases: it never injects an application port
     * (repositories, stores, TransactionRunner, publishers) or a domain repository. Violations that existed when the
     * rule landed are frozen in the service's archunit_store (see its archunit.properties); a new one fails the build.
     * Fixing a frozen violation removes its line from the store: commit the store with the fix.
     */
    public static ArchRule inboundAdaptersCallUseCasesOnly(String rootPackage) {
        return FreezingArchRule.freeze(inboundAdapterRule(rootPackage));
    }

    /** The unfrozen rule; package-private for LayerRulesTest. */
    static ArchRule inboundAdapterRule(String rootPackage) {
        return noClasses().that(inboundAdapterIn(rootPackage + ".infrastructure.."))
                .should().dependOnClassesThat().resideInAnyPackage(
                        rootPackage + ".application.port..", rootPackage + ".domain.repository..")
                .as("inbound adapters (controllers, listeners, scheduled jobs) call use cases only (#874)");
    }

    private static DescribedPredicate<JavaClass> inboundAdapterIn(String infrastructure) {
        DescribedPredicate<JavaClass> inInfrastructure = resideInAnyPackage(infrastructure);
        return new DescribedPredicate<>("inbound adapters in " + infrastructure) {
            @Override
            public boolean test(JavaClass type) {
                if (!inInfrastructure.test(type)) return false;
                if (INBOUND_CLASS_ANNOTATIONS.stream().anyMatch(type::isAnnotatedWith)) return true;
                return type.getMethods().stream()
                        .anyMatch(method -> INBOUND_METHOD_ANNOTATIONS.stream().anyMatch(method::isAnnotatedWith));
            }
        };
    }

    public static ArchRule sharedKernelMustNotDependOnInfrastructure(String rootPackage, String kernelPackage) {
        return noClasses().that().resideInAPackage(rootPackage + "." + kernelPackage + "..")
                .should().dependOnClassesThat().resideInAPackage(rootPackage + ".infrastructure..");
    }

    public static ArchRule noPackageCycles(String rootPackage) {
        return SlicesRuleDefinition.slices().matching(rootPackage + ".(*)..").should().beFreeOfCycles();
    }

    private static ArchCondition<JavaClass> useSpringStereotypesOnly(Set<String> allowedValueUsers) {
        return new ArchCondition<>("use only @Service/@Component (D102) and leave transactions to infrastructure (D44)") {
            @Override
            public void check(JavaClass source, ConditionEvents events) {
                for (var dependency : source.getDirectDependenciesFromSelf()) {
                    JavaClass target = dependency.getTargetClass();
                    boolean stereotype = ALLOWED_SPRING_STEREOTYPES.contains(target.getName());
                    boolean existingValueUsage = target.getName().equals(VALUE_ANNOTATION)
                            && allowedValueUsers.contains(source.getName());
                    if (SPRING_OR_TRANSACTION.test(target) && !stereotype && !existingValueUsage) {
                        events.add(SimpleConditionEvent.violated(dependency, dependency.getDescription()));
                    }
                }
            }
        };
    }
}

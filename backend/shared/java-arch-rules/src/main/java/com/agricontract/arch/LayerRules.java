package com.agricontract.arch;

import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAnyPackage;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.AccessTarget;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.CompositeArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import com.tngtech.archunit.library.dependencies.SlicesRuleDefinition;
import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

public final class LayerRules {

    private static final String VALUE_ANNOTATION = "org.springframework.beans.factory.annotation.Value";
    private static final String ASYNC = "org.springframework.scheduling.annotation.Async";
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

    /**
     * Reviewed exceptions to staysOnItsThread; each copies the correlationId to its thread and clears it there.
     * BoundedBackgroundTasks (#876): the public recovery step answers before it looks the phone up, so neither the
     * answer nor its timing tells whether the phone has an account.
     */
    private static final Set<String> MAY_USE_ANOTHER_THREAD = Set.of(
            "com.agricontract.user.infrastructure.scheduling.BoundedBackgroundTasks");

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
                        .should(useSpringStereotypesOnly(allowedValueUsers)))
                .and(staysOnItsThread(rootPackage));
    }

    /**
     * D185: the correlationId of logs and root events lives in the MDC of one thread. Code that needs another thread
     * must copy the id there and clear it in finally; it then gets its own exception to this rule, in review.
     */
    static ArchRule staysOnItsThread(String rootPackage) {
        return noClasses().that().resideInAPackage(rootPackage + "..")
                .should(useAnotherThread())
                .as("code stays on the thread of its request, message or job, or the correlationId is lost (D185)");
    }

    private static ArchCondition<JavaClass> useAnotherThread() {
        return new ArchCondition<>("hand work to another thread") {
            @Override
            public void check(JavaClass source, ConditionEvents events) {
                if (MAY_USE_ANOTHER_THREAD.contains(source.getName())) return;
                if (source.isAnnotatedWith(ASYNC)) {
                    events.add(SimpleConditionEvent.satisfied(source, source.getName() + " is @Async"));
                }
                source.getMethods().stream().filter(method -> method.isAnnotatedWith(ASYNC)).forEach(method ->
                        events.add(SimpleConditionEvent.satisfied(method, method.getFullName() + " is @Async")));
                source.getCodeUnitCallsFromSelf().stream().filter(call -> startsThread(call.getTarget()))
                        .forEach(call -> events.add(SimpleConditionEvent.satisfied(call, call.getDescription())));
            }
        };
    }

    private static boolean startsThread(AccessTarget.CodeUnitCallTarget target) {
        JavaClass owner = target.getOwner();
        return owner.getName().equals("java.util.concurrent.Executors")
                || owner.isAssignableTo("java.util.concurrent.Executor")
                || owner.isAssignableTo(Thread.class)
                        && Set.of("<init>", "start", "startVirtualThread", "ofVirtual", "ofPlatform")
                                .contains(target.getName())
                || owner.isAssignableTo("java.util.concurrent.CompletableFuture") && target.getName().endsWith("Async")
                || target.getName().equals("parallelStream")
                || target.getName().equals("parallel") && owner.getName().startsWith("java.util.stream.");
    }

    /**
     * #874. A controller, Rabbit listener or scheduled job only calls use cases: it never injects an application port
     * (repositories, stores, TransactionRunner, publishers) or a domain repository.
     */
    public static ArchRule inboundAdaptersCallUseCasesOnly(String rootPackage) {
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

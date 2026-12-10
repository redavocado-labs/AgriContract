package com.agricontract.inspection;

import com.agricontract.arch.LayerRules;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

@AnalyzeClasses(packages = "com.agricontract.inspection", importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {
    @ArchTest
    static final ArchRule layers = LayerRules.forService("com.agricontract.inspection");

    @ArchTest
    static final ArchRule level2WebOnlyDelegates = com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses()
            .that().haveSimpleName("Level2Controller").should().dependOnClassesThat()
            .resideInAnyPackage("..infrastructure.persistence..", "org.springframework.jdbc..", "org.springframework.transaction..", "..application.port..");
    @ArchTest
    static final ArchRule level2WebHasTypedBodies = com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses()
            .that().haveSimpleName("Level2Controller").should().dependOnClassesThat().haveFullyQualifiedName("java.util.Map");
    @ArchTest
    static final ArchRule applicationHasNoHttpSqlOrJson = com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses()
            .that().resideInAnyPackage("..application..", "..domain..").should().dependOnClassesThat()
            .resideInAnyPackage("org.springframework.web..", "org.springframework.jdbc..", "java.sql..", "com.fasterxml.jackson..");

    @ArchTest
    static final ArchRule inboundAdapters = LayerRules.inboundAdaptersCallUseCasesOnly("com.agricontract.inspection");
}

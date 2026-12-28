package com.agricontract.inspection;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

@AnalyzeClasses(packages = "com.agricontract.inspection", importOptions = ImportOption.DoNotIncludeTests.class)
class InspectorReadArchitectureTest {
    @ArchTest static final ArchRule controllersDelegateToUseCases = noClasses()
            .that().haveSimpleName("InspectorReportController").or().haveSimpleName("StaffInspectionController")
            .should().dependOnClassesThat().resideInAnyPackage("..application.port..", "..infrastructure.persistence..",
                    "..infrastructure.client..", "org.springframework.jdbc..", "org.springframework.transaction..");
}

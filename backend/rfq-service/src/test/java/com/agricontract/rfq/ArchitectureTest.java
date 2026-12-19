package com.agricontract.rfq;

import com.agricontract.arch.LayerRules;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

@AnalyzeClasses(packages = "com.agricontract.rfq", importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {
    @ArchTest
    static final ArchRule layers = LayerRules.forService("com.agricontract.rfq");

    @ArchTest
    static final ArchRule inboundAdapters = LayerRules.inboundAdaptersCallUseCasesOnly("com.agricontract.rfq");

    @ArchTest
    static final ArchRule noCycles = LayerRules.noPackageCycles("com.agricontract.rfq");
}

package com.pfos.common;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.syntax.ArchRuleDefinition;

@AnalyzeClasses(packages = "com.pfos.common", importOptions = ImportOption.DoNotIncludeTests.class)
class CoreArchitectureTest {

    @ArchTest
    static final ArchRule coreMustNotDependOnSpringOrJackson =
            ArchRuleDefinition.noClasses()
                    .should().dependOnClassesThat()
                    .resideInAnyPackage("org.springframework..", "tools.jackson..", "com.fasterxml..");
}

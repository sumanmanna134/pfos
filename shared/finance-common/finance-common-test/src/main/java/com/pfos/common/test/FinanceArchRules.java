package com.pfos.common.test;

import com.pfos.common.api.ApiResponse;
import com.pfos.common.web.RawResponse;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaModifier;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.syntax.ArchRuleDefinition;
import com.tngtech.archunit.library.GeneralCodingRules;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.stereotype.Repository;
import org.springframework.web.bind.annotation.RestController;

public final class FinanceArchRules {

    private static final List<String> FORBIDDEN_COMMON_NOUNS =
            List.of("Loan", "Budget", "Posting", "Category", "Ledger", "Transaction");

    private FinanceArchRules() {
    }

    public static ArchRule noFloatOrDoubleInMoneyOrDomain() {
        return ArchRuleDefinition.noFields()
                .that().areDeclaredInClassesThat().resideInAnyPackage("..domain..", "..money..")
                .should().haveRawType(double.class)
                .orShould().haveRawType(float.class)
                .orShould().haveRawType(Double.class)
                .orShould().haveRawType(Float.class)
                .allowEmptyShould(true)
                .as("No float or double fields allowed in domain or money packages (NFR-COR-001)");
    }

    public static ArchRule noFloatOrDoubleMethodsInMoneyOrDomain() {
        return ArchRuleDefinition.noMethods()
                .that().areDeclaredInClassesThat().resideInAnyPackage("..domain..", "..money..")
                .should().haveRawReturnType(double.class)
                .orShould().haveRawReturnType(float.class)
                .orShould().haveRawReturnType(Double.class)
                .orShould().haveRawReturnType(Float.class)
                .allowEmptyShould(true)
                .as("No float or double return types allowed in domain or money packages (NFR-COR-001)");
    }

    public static ArchRule controllersMustNotAccessRepositories() {
        return ArchRuleDefinition.noClasses()
                .that().areAnnotatedWith(RestController.class)
                .or().areAnnotatedWith(Controller.class)
                .should().dependOnClassesThat().resideInAnyPackage("..repository..")
                .orShould().dependOnClassesThat().areAnnotatedWith(Repository.class)
                .allowEmptyShould(true);
    }

    public static ArchRule controllerMethodsMustReturnApiResponse() {
        return ArchRuleDefinition.methods()
                .that().areDeclaredInClassesThat().areAnnotatedWith(RestController.class)
                .and().arePublic()
                .and().areNotAnnotatedWith(RawResponse.class)
                .should().haveRawReturnType(ApiResponse.class)
                .orShould().haveRawReturnType(ResponseEntity.class)
                .allowEmptyShould(true);
    }

    public static ArchRule noJavaUtilLogging() {
        return GeneralCodingRules.NO_CLASSES_SHOULD_USE_JAVA_UTIL_LOGGING;
    }

    public static ArchRule noStandardStreams() {
        return GeneralCodingRules.NO_CLASSES_SHOULD_ACCESS_STANDARD_STREAMS;
    }

    public static ArchRule noFieldInjection() {
        return GeneralCodingRules.NO_CLASSES_SHOULD_USE_FIELD_INJECTION.allowEmptyShould(true);
    }

    public static void checkAll(String basePackage) {
        JavaClasses classes = new ClassFileImporter()
                .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                .importPackages(basePackage);
        noFloatOrDoubleInMoneyOrDomain().check(classes);
        noFloatOrDoubleMethodsInMoneyOrDomain().check(classes);
        controllersMustNotAccessRepositories().check(classes);
        controllerMethodsMustReturnApiResponse().check(classes);
        noJavaUtilLogging().check(classes);
        noStandardStreams().check(classes);
        noFieldInjection().check(classes);
    }

    public static void checkCommonHasNoDomainNouns() {
        JavaClasses classes = new ClassFileImporter()
                .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                .importPackages("com.pfos.common");
        classes.stream()
                .filter(c -> !c.getModifiers().contains(JavaModifier.SYNTHETIC))
                .filter(c -> !c.getName().equals("com.pfos.common.error.ErrorCategory"))
                .forEach(c -> {
                    for (String noun : FORBIDDEN_COMMON_NOUNS) {
                        if (c.getSimpleName().contains(noun)) {
                            throw new AssertionError("finance-common must not contain domain noun '" + noun + "': " + c.getName());
                        }
                    }
                });
    }
}

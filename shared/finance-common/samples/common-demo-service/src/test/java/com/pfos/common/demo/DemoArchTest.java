package com.pfos.common.demo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pfos.common.demo.money.BadFloatMoneyFixture;
import com.pfos.common.error.CommonErrorCode;
import com.pfos.common.test.ErrorCodeConformance;
import com.pfos.common.test.FinanceArchRules;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import org.junit.jupiter.api.Test;

class DemoArchTest {

    @Test
    void demoAndCommonSatisfyFinanceArchRules() {
        FinanceArchRules.checkAll("com.pfos.common.demo");
        FinanceArchRules.checkCommonHasNoDomainNouns();
        ErrorCodeConformance.verify(CommonErrorCode.class);
    }

    @Test
    void floatInMoneyPackageFailsArchRuleAndNamesOffender() {
        var badClasses = new ClassFileImporter().importClasses(BadFloatMoneyFixture.class);
        assertThatThrownBy(() -> FinanceArchRules.noFloatOrDoubleInMoneyOrDomain().check(badClasses))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("BadFloatMoneyFixture");
    }
}

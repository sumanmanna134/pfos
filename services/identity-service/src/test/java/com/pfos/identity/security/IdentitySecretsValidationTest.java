package com.pfos.identity.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pfos.identity.support.IdentityTestSecrets;
import java.util.Base64;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

class IdentitySecretsValidationTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withUserConfiguration(SecretsValidationConfig.class);

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(IdentitySecurityProperties.class)
    static class SecretsValidationConfig {
        @org.springframework.context.annotation.Bean
        IdentitySecretsValidator identitySecretsValidator(IdentitySecurityProperties properties) {
            return new IdentitySecretsValidator(properties);
        }
    }

    @Test
    void acceptsValidSecretsAtStartup() {
        contextRunner
                .withPropertyValues(
                        "pfos.identity.gateway-client-secret=" + IdentityTestSecrets.GATEWAY_SECRET,
                        "pfos.identity.pii-pepper=" + IdentityTestSecrets.PII_PEPPER)
                .run(ctx -> assertThat(ctx).hasNotFailed());
    }

    @Test
    void failsFastOnBlankOrShortGatewaySecretWithoutLeakingValue() {
        String shortSecret = "a".repeat(31);
        contextRunner
                .withPropertyValues(
                        "pfos.identity.gateway-client-secret=   ",
                        "pfos.identity.pii-pepper=" + IdentityTestSecrets.PII_PEPPER)
                .run(ctx -> assertThat(ctx.getStartupFailure())
                        .isInstanceOf(IllegalStateException.class)
                        .hasMessageContaining("identity_gateway_client_secret"));

        var shortProps = new IdentitySecurityProperties(IdentityTestSecrets.PII_PEPPER, shortSecret);
        assertThatThrownBy(shortProps::requireGatewayClientSecret)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("identity_gateway_client_secret")
                .hasMessageNotContaining(shortSecret);
    }

    @Test
    void failsFastOnNonBase64UrlOrShortPiiPepperWithoutLeakingValue() {
        String badBase64Url = "abc+def/ghi=jklmnopqrstuvwxyz0123456789ABCD";
        String shortPepper = Base64.getUrlEncoder().withoutPadding().encodeToString(new byte[16]);

        contextRunner
                .withPropertyValues(
                        "pfos.identity.gateway-client-secret=" + IdentityTestSecrets.GATEWAY_SECRET,
                        "pfos.identity.pii-pepper=" + badBase64Url)
                .run(ctx -> assertThat(ctx.getStartupFailure())
                        .isInstanceOf(IllegalStateException.class)
                        .hasMessageContaining("identity_pii_pepper")
                        .hasMessageNotContaining(badBase64Url));

        var shortProps = new IdentitySecurityProperties(shortPepper, IdentityTestSecrets.GATEWAY_SECRET);
        assertThatThrownBy(shortProps::requirePiiPepperBytes)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("identity_pii_pepper")
                .hasMessageNotContaining(shortPepper);
    }
}

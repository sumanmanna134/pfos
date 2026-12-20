package com.pfos.identity.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pfos.identity.support.IdentityTestSecrets;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;

class GatewayBasicAuthenticationProviderTest {

    private static final String SECRET = IdentityTestSecrets.GATEWAY_SECRET;

    private final GatewayBasicAuthenticationProvider provider = new GatewayBasicAuthenticationProvider(
            new IdentitySecurityProperties(IdentityTestSecrets.PII_PEPPER, SECRET));

    @Test
    void authenticatesExactGatewayCredentialsAndErasesPresentedSecret() {
        Authentication result = provider.authenticate(
                UsernamePasswordAuthenticationToken.unauthenticated("gateway", SECRET));

        assertThat(result).isNotNull();
        assertThat(result.isAuthenticated()).isTrue();
        assertThat(result.getName()).isEqualTo("gateway");
        assertThat(result.getCredentials()).isNull();
        assertThat(result.getAuthorities())
                .extracting(a -> a.getAuthority())
                .containsExactly("ROLE_INTERNAL_GATEWAY");
    }

    @Test
    void rejectsNegativeCredentialCasesWithoutLeakingSecret() {
        String flippedLastChar = SECRET.substring(0, SECRET.length() - 1)
                + (SECRET.endsWith("s") ? "X" : "s");
        String prefix = SECRET.substring(0, SECRET.length() - 1);

        assertBad("gateway", "completely-wrong-secret");
        assertBad("not-gateway", SECRET);
        assertBad("gateway", null);
        assertBad("gateway", flippedLastChar);
        assertBad("gateway", prefix);
    }

    private void assertBad(String user, String credentials) {
        var token = UsernamePasswordAuthenticationToken.unauthenticated(user, credentials);
        assertThatThrownBy(() -> provider.authenticate(token))
                .isInstanceOf(BadCredentialsException.class)
                .hasMessage("Invalid gateway client credentials");
    }
}

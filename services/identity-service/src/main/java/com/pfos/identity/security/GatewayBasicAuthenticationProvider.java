package com.pfos.identity.security;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

/**
 * Authenticates the API Gateway via HTTP Basic (`gateway:<identity_gateway_client_secret>`)
 * by comparing SHA-256 digests in constant time without retaining the plaintext secret.
 */
final class GatewayBasicAuthenticationProvider implements AuthenticationProvider {

    static final String GATEWAY_USERNAME = "gateway";
    static final String ROLE_INTERNAL_GATEWAY = "ROLE_INTERNAL_GATEWAY";

    private final byte[] expectedUserDigest;
    private final byte[] expectedSecretDigest;

    GatewayBasicAuthenticationProvider(IdentitySecurityProperties properties) {
        this.expectedUserDigest = sha256(GATEWAY_USERNAME);
        this.expectedSecretDigest = sha256(properties.requireGatewayClientSecret());
    }

    @Override
    public @Nullable Authentication authenticate(Authentication authentication) throws AuthenticationException {
        String presentedUser = authentication.getName();
        String presentedSecret = authentication.getCredentials() == null
                ? ""
                : authentication.getCredentials().toString();

        boolean userMatches = MessageDigest.isEqual(
                expectedUserDigest,
                sha256(presentedUser == null ? "" : presentedUser));
        boolean secretMatches = MessageDigest.isEqual(
                expectedSecretDigest,
                sha256(presentedSecret));

        if (!(userMatches & secretMatches)) {
            throw new BadCredentialsException("Invalid gateway client credentials");
        }

        return UsernamePasswordAuthenticationToken.authenticated(
                GATEWAY_USERNAME,
                null,
                List.of(new SimpleGrantedAuthority(ROLE_INTERNAL_GATEWAY)));
    }

    @Override
    public boolean supports(Class<?> authentication) {
        return UsernamePasswordAuthenticationToken.class.isAssignableFrom(authentication);
    }

    private static byte[] sha256(String value) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 MessageDigest unavailable", ex);
        }
    }
}

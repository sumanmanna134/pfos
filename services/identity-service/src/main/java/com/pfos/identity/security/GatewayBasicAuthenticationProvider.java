package com.pfos.identity.security;

import org.jspecify.annotations.Nullable;
import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;

final class GatewayBasicAuthenticationProvider implements AuthenticationProvider {
    static final String GATEWAY_USERNAME="gateway";
    static final String ROLE_INTERNAL_GATEWAY="ROLE_INTERNAL_GATEWAY";
    private final IdentitySecurityProperties properties;

    GatewayBasicAuthenticationProvider(IdentitySecurityProperties properties) {
        this.properties = properties;
    }

    @Override
    public @Nullable Authentication authenticate(Authentication authentication) throws AuthenticationException {
        String configuredSecret = properties.gatewayClientSecret();
        if(configuredSecret==null || configuredSecret.isBlank()){
            throw new BadCredentialsException("Gateway client secret is not configured");
        }

        String presentedUser = authentication.getName();
        String presentedSecret = authentication.getCredentials() == null
            ? ""
            : authentication.getCredentials().toString();
        boolean userMatches = MessageDigest.isEqual(
            GATEWAY_USERNAME.getBytes(StandardCharsets.UTF_8),
            (presentedUser==null ? "":presentedUser).getBytes(StandardCharsets.UTF_8)
        );
        boolean secretMatches = MessageDigest.isEqual(
            configuredSecret.getBytes(StandardCharsets.UTF_8),
            presentedSecret.getBytes(StandardCharsets.UTF_8)
        );

        if(!(userMatches && secretMatches)){
            throw new BadCredentialsException("Invalid gateway client credentials");
        }

        return UsernamePasswordAuthenticationToken.authenticated(GATEWAY_USERNAME, null, List.of(new SimpleGrantedAuthority(ROLE_INTERNAL_GATEWAY)));

    }

    @Override
    public boolean supports(Class<?> authentication) {
        return UsernamePasswordAuthenticationToken.class.isAssignableFrom(authentication);
    }
}

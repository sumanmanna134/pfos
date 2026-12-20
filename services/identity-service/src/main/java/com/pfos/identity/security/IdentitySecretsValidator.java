package com.pfos.identity.security;

import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.stereotype.Component;

/**
 * Validates mandatory startup secrets (`identity_gateway_client_secret`, `identity_pii_pepper`)
 * once singletons initialize so misconfigured containers fail fast instead of silently degrading.
 */
@Component
public class IdentitySecretsValidator implements SmartInitializingSingleton {

    private final IdentitySecurityProperties properties;

    public IdentitySecretsValidator(IdentitySecurityProperties properties) {
        this.properties = properties;
    }

    @Override
    public void afterSingletonsInstantiated() {
        properties.requireGatewayClientSecret();
        properties.requirePiiPepperBytes();
    }
}

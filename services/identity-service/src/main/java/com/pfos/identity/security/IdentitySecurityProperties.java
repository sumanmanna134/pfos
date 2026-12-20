package com.pfos.identity.security;

import java.util.Base64;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "pfos.identity")
public record IdentitySecurityProperties(String piiPepper, String gatewayClientSecret) {

    private static final int MIN_GATEWAY_SECRET_CHARS = 32;
    private static final int MIN_PEPPER_BYTES = 32;

    public String requirePiiPepper() {
        requirePiiPepperBytes();
        return piiPepper.trim();
    }

    public byte[] requirePiiPepperBytes() {
        if (piiPepper == null || piiPepper.isBlank()) {
            throw new IllegalStateException("identity_pii_pepper must be base64url of >= 32 random bytes");
        }
        byte[] decoded;
        try {
            decoded = Base64.getUrlDecoder().decode(piiPepper.trim());
        } catch (IllegalArgumentException ex) {
            throw new IllegalStateException("identity_pii_pepper must be base64url of >= 32 random bytes", ex);
        }
        if (decoded.length < MIN_PEPPER_BYTES) {
            throw new IllegalStateException("identity_pii_pepper must be base64url of >= 32 random bytes");
        }
        return decoded;
    }

    public String requireGatewayClientSecret() {
        if (gatewayClientSecret == null || gatewayClientSecret.isBlank()) {
            throw new IllegalStateException(
                    "identity_gateway_client_secret must be configured and at least 32 characters");
        }
        String trimmed = gatewayClientSecret.trim();
        if (trimmed.length() < MIN_GATEWAY_SECRET_CHARS) {
            throw new IllegalStateException(
                    "identity_gateway_client_secret must be configured and at least 32 characters");
        }
        return trimmed;
    }
}

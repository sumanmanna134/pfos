package com.pfos.identity.security;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "pfos.identity")
public record IdentitySecurityProperties (String piiPepper, String gatewayClientSecret){
    public String requirePiiPepper(){
        if(piiPepper==null || piiPepper.isBlank()){
            throw new IllegalStateException(
                "pfos.identity.pii-pepper (identity_pii_pepper secret) must be configured"
            );
        }
        return piiPepper;
    }

    public String requireGatewayClientSecret(){
        if(gatewayClientSecret==null || gatewayClientSecret.isBlank()){
            throw new IllegalStateException("pfos.identity.gateway-client-secret (identity_gateway_client_secret secret) must be configured");
        }

        return gatewayClientSecret;
    }

}

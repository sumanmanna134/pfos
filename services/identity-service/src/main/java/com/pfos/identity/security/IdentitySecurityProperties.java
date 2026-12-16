package com.pfos.identity.security;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "pfos.identity")
public record IdentitySecurityProperties (String piiPepper){
    public String requirePiiPepper(){
        if(piiPepper==null || piiPepper.isBlank()){
            throw new IllegalStateException(
                "pfos.identity.pii-pepper (identity_pii_pepper secret) must be configured"
            );
        }
        return piiPepper;
    }

}

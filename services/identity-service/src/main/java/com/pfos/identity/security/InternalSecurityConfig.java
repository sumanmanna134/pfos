package com.pfos.identity.security;

import com.pfos.common.security.PfosSecurityErrorHandlers;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;

@Configuration(proxyBeanMethods = false)
public class InternalSecurityConfig {
    @Bean
    @Order(Ordered.HIGHEST_PRECEDENCE+10)
    public SecurityFilterChain internalGatewaySecurityFilterChain(HttpSecurity http,
                                                                  IdentitySecurityProperties properties,
                                                                  PfosSecurityErrorHandlers handlers
                                                                  ) throws Exception {
        return http
            .securityMatcher("/internal/**")
            .csrf(AbstractHttpConfigurer::disable)
            .sessionManagement(sm->sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .exceptionHandling(eh->
                eh.authenticationEntryPoint(handlers).accessDeniedHandler(handlers)
            ).authenticationProvider(new GatewayBasicAuthenticationProvider(properties))
            .httpBasic(hb->hb.authenticationEntryPoint(handlers))
            .oauth2ResourceServer(oauth2->
                oauth2.authenticationEntryPoint(handlers)
                    .jwt(Customizer.withDefaults())
            )
            .authorizeHttpRequests(auth->
                auth.requestMatchers(HttpMethod.GET, "/internal/.well-known/jwks.json").permitAll()
                    .anyRequest().hasRole("INTERNAL_GATEWAY")
            ).build();

    }
}

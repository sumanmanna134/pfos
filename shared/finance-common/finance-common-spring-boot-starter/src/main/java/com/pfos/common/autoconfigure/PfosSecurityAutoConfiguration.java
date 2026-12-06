package com.pfos.common.autoconfigure;

import com.pfos.common.security.CurrentOwnerArgumentResolver;
import com.pfos.common.security.PfosSecurityErrorHandlers;
import com.pfos.common.web.ErrorResponseFactory;
import java.time.Duration;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.security.autoconfigure.actuate.web.servlet.EndpointRequest;
import org.springframework.context.annotation.Bean;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtIssuerValidator;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@AutoConfiguration(after = PfosWebAutoConfiguration.class)
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
public class PfosSecurityAutoConfiguration implements WebMvcConfigurer {

    @Override
    public void addArgumentResolvers(List<HandlerMethodArgumentResolver> resolvers) {
        resolvers.add(new CurrentOwnerArgumentResolver());
    }

    @Bean
    @ConditionalOnMissingBean
    public PfosSecurityErrorHandlers pfosSecurityErrorHandlers(ErrorResponseFactory factory) {
        return new PfosSecurityErrorHandlers(factory);
    }

    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnProperty(prefix = "pfos.security", name = "jwks-uri")
    public JwtDecoder pfosJwtDecoder(
            PfosCommonProperties properties,
            @Value("${spring.application.name:pfos-service}") String applicationName) {
        PfosCommonProperties.Security sec = properties.getSecurity();
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withJwkSetUri(sec.getJwksUri())
                .jwsAlgorithm(SignatureAlgorithm.ES256)
                .build();
        OAuth2TokenValidator<Jwt> validator = new DelegatingOAuth2TokenValidator<>(
                new JwtTimestampValidator(Duration.ofSeconds(sec.getClockSkewSeconds())),
                new JwtIssuerValidator(sec.getIssuer()),
                new JwtClaimValidator<List<String>>("aud", aud -> aud != null && aud.contains(applicationName)));
        decoder.setJwtValidator(validator);
        return decoder;
    }

    @Bean
    @Order(Ordered.HIGHEST_PRECEDENCE)
    @ConditionalOnMissingBean(name = "pfosActuatorChain")
    public SecurityFilterChain pfosActuatorChain(HttpSecurity http) throws Exception {
        return http
                .securityMatcher(EndpointRequest.to("health", "prometheus"))
                .authorizeHttpRequests(auth -> auth.anyRequest().permitAll())
                .csrf(AbstractHttpConfigurer::disable)
                .build();
    }

    @Bean
    @ConditionalOnMissingBean(name = "pfosSecurityFilterChain")
    public SecurityFilterChain pfosSecurityFilterChain(
            HttpSecurity http,
            PfosCommonProperties properties,
            PfosSecurityErrorHandlers errorHandlers) throws Exception {
        String[] publicPaths = properties.getSecurity().getPublicPaths().toArray(String[]::new);
        return http
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .exceptionHandling(eh -> eh
                        .authenticationEntryPoint(errorHandlers)
                        .accessDeniedHandler(errorHandlers))
                .authorizeHttpRequests(auth -> {
                    auth.requestMatchers("/error").permitAll();
                    if (publicPaths.length > 0) {
                        auth.requestMatchers(publicPaths).permitAll();
                    }
                    auth.anyRequest().authenticated();
                })
                .oauth2ResourceServer(oauth2 -> oauth2
                        .authenticationEntryPoint(errorHandlers)
                        .jwt(jwt -> {}))
                .build();
    }
}

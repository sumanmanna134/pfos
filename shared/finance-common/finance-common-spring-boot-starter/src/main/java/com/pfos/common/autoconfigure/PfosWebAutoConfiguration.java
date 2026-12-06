package com.pfos.common.autoconfigure;

import com.pfos.common.time.ClockProvider;
import com.pfos.common.web.ApiResponses;
import com.pfos.common.web.ErrorResponseFactory;
import com.pfos.common.web.GlobalExceptionHandler;
import com.pfos.common.web.PfosErrorController;
import com.pfos.common.web.RequestContextFilter;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import tools.jackson.databind.ObjectMapper;

@AutoConfiguration(
        after = {PfosCommonPropertiesAutoConfiguration.class, PfosJacksonAutoConfiguration.class},
        beforeName = "org.springframework.boot.webmvc.autoconfigure.error.ErrorMvcAutoConfiguration")
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
public class PfosWebAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    public ApiResponses apiResponses(ClockProvider clockProvider, PfosCommonProperties properties) {
        return new ApiResponses(clockProvider, properties);
    }

    @Bean
    @ConditionalOnMissingBean
    public RequestContextFilter pfosRequestContextFilter() {
        return new RequestContextFilter();
    }

    @Bean
    @ConditionalOnMissingBean
    public ErrorResponseFactory errorResponseFactory(ApiResponses apiResponses, ObjectMapper objectMapper) {
        return new ErrorResponseFactory(apiResponses, objectMapper);
    }

    @Bean
    @ConditionalOnMissingBean
    public GlobalExceptionHandler globalExceptionHandler(ErrorResponseFactory factory) {
        return new GlobalExceptionHandler(factory);
    }

    @Bean
    @ConditionalOnMissingBean
    public PfosErrorController pfosErrorController(ErrorResponseFactory factory) {
        return new PfosErrorController(factory);
    }
}

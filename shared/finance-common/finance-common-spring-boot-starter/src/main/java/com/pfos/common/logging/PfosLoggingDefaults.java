package com.pfos.common.logging;

import java.util.Map;
import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.boot.SpringApplication;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;

public class PfosLoggingDefaults implements EnvironmentPostProcessor, Ordered {

    private static final String PROPERTY_SOURCE_NAME = "pfos-logging-defaults";

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        if (environment.getPropertySources().contains(PROPERTY_SOURCE_NAME)) {
            return;
        }
        environment.getPropertySources().addLast(new MapPropertySource(PROPERTY_SOURCE_NAME, Map.of(
                "logging.structured.format.console", "ecs",
                "logging.structured.json.customizer", PfosStructuredLoggingCustomizer.class.getName(),
                "management.otlp.tracing.export.enabled", "false",
                "management.otlp.logging.export.enabled", "false",
                "management.otlp.metrics.export.enabled", "false")));
    }

    @Override
    public int getOrder() {
        return Ordered.LOWEST_PRECEDENCE;
    }
}

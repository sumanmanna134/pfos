package com.pfos.common.test;

import org.springframework.test.context.DynamicPropertyRegistry;
import org.testcontainers.postgresql.PostgreSQLContainer;

public final class PostgresFixture {

    private static final PostgreSQLContainer CONTAINER = new PostgreSQLContainer("postgres:17-alpine")
            .withDatabaseName("pfos_test")
            .withUsername("pfos")
            .withPassword("pfos");

    static {
        CONTAINER.start();
    }

    private PostgresFixture() {
    }

    public static PostgreSQLContainer instance() {
        return CONTAINER;
    }

    public static void registerProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", CONTAINER::getJdbcUrl);
        registry.add("spring.datasource.username", CONTAINER::getUsername);
        registry.add("spring.datasource.password", CONTAINER::getPassword);
    }
}

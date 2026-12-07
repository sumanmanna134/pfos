package com.pfos.common.test;

import org.springframework.test.context.DynamicPropertyRegistry;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

public final class PostgresFixture {

    private static final DockerImageName IMAGE = DockerImageName
            .parse("postgres:17-trixie@sha256:97fb53376be3e4fb1a8a61421daa69dcc3bf2fa39bda3259f5245f9a455af1a9")
            .asCompatibleSubstituteFor("postgres");

    private static final PostgreSQLContainer CONTAINER = new PostgreSQLContainer(IMAGE)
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

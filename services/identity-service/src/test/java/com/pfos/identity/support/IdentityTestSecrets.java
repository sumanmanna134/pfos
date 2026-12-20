package com.pfos.identity.support;

import com.pfos.common.test.PostgresFixture;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import org.springframework.test.context.DynamicPropertyRegistry;

public final class IdentityTestSecrets {

    public static final String APP_PASS = "svc_test_pw";
    public static final String MIG_PASS = "mig_test_pw";
    public static final String GATEWAY_SECRET = "test-gateway-client-secret-32bytes";
    public static final String PII_PEPPER = "dGVzdC1wZXBwZXItMzItYnl0ZXMtZm9yLXBwby03LXZhbGlkYXRpb24";

    private IdentityTestSecrets() {
    }

    public static void registerIdentityDatasource(DynamicPropertyRegistry registry) throws Exception {
        var pg = PostgresFixture.instance();
        try (Connection conn = DriverManager.getConnection(pg.getJdbcUrl(), pg.getUsername(), pg.getPassword());
             Statement st = conn.createStatement()) {
            st.execute("""
                    DO $$
                    BEGIN
                        IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'identity_migrator') THEN
                            CREATE ROLE identity_migrator LOGIN NOINHERIT PASSWORD '%s';
                        END IF;
                        IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'identity_svc') THEN
                            CREATE ROLE identity_svc LOGIN PASSWORD '%s';
                        END IF;
                    END
                    $$;
                    CREATE SCHEMA IF NOT EXISTS identity AUTHORIZATION identity_migrator;
                    GRANT USAGE ON SCHEMA identity TO identity_svc;
                    ALTER DEFAULT PRIVILEGES FOR ROLE identity_migrator IN SCHEMA identity
                        GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO identity_svc;
                    ALTER DEFAULT PRIVILEGES FOR ROLE identity_migrator IN SCHEMA identity
                        GRANT USAGE, SELECT ON SEQUENCES TO identity_svc;
                    """.formatted(MIG_PASS, APP_PASS));
        }
        String jdbcUrl = pg.getJdbcUrl() + "&currentSchema=identity";
        registry.add("spring.datasource.url", () -> jdbcUrl);
        registry.add("spring.datasource.username", () -> "identity_svc");
        registry.add("spring.datasource.password", () -> APP_PASS);
        registry.add("spring.flyway.url", () -> jdbcUrl);
        registry.add("spring.flyway.user", () -> "identity_migrator");
        registry.add("spring.flyway.password", () -> MIG_PASS);
        registry.add("management.server.port", () -> "0");
    }

    public static void registerDatasourceAndSecrets(DynamicPropertyRegistry registry) throws Exception {
        registerIdentityDatasource(registry);
        registry.add("pfos.identity.gateway-client-secret", () -> GATEWAY_SECRET);
        registry.add("pfos.identity.pii-pepper", () -> PII_PEPPER);
    }
}

package com.pfos.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pfos.common.test.FinanceArchRules;
import com.pfos.common.test.PostgresFixture;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalManagementPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.client.RestClient;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class IdentityServiceApplicationIT {

    private static final String APP_PASS = "svc_test_pw";
    private static final String MIG_PASS = "mig_test_pw";

    @LocalManagementPort
    private int managementPort;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @DynamicPropertySource
    static void configureDatasource(DynamicPropertyRegistry registry) throws Exception {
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

    @Test
    void contextStartsWithSeparatedDatasourcesAndManagementProbes() {
        String currentUser = jdbcTemplate.queryForObject("SELECT current_user", String.class);
        assertThat(currentUser).isEqualTo("identity_svc");

        String historyOwner = jdbcTemplate.queryForObject(
                "SELECT tableowner FROM pg_tables WHERE schemaname = 'identity' AND tablename = 'flyway_schema_history'",
                String.class);
        assertThat(historyOwner).isEqualTo("identity_migrator");

        RestClient client = RestClient.create("http://127.0.0.1:" + managementPort);
        String health = client.get().uri("/actuator/health").retrieve().body(String.class);
        assertThat(health).contains("\"status\":\"UP\"");

        String prometheus = client.get().uri("/actuator/prometheus").retrieve().body(String.class);
        assertThat(prometheus).contains("jvm_");
    }

    @Test
    void identityModuleSatisfiesFinanceArchRules() {
        FinanceArchRules.checkAll("com.pfos.identity");
    }

    @Test
    void identityRuntimeRoleAllowsDmlButDeniesDdlAndTruncate() throws Exception {
        String jdbcUrl = PostgresFixture.instance().getJdbcUrl() + "&currentSchema=identity";
        try (Connection migrator = DriverManager.getConnection(jdbcUrl, "identity_migrator", MIG_PASS);
             Statement st = migrator.createStatement()) {
            st.execute("CREATE TABLE IF NOT EXISTS identity.role_check_probe (id INTEGER PRIMARY KEY)");
        }

        try (Connection svc = DriverManager.getConnection(jdbcUrl, "identity_svc", APP_PASS);
             Statement st = svc.createStatement()) {
            st.execute("INSERT INTO identity.role_check_probe (id) VALUES (1)");
            assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM identity.role_check_probe", Integer.class))
                    .isEqualTo(1);

            assertThatThrownBy(() -> st.execute("CREATE TABLE identity.t (id INTEGER)"))
                    .isInstanceOf(SQLException.class)
                    .satisfies(ex -> {
                        SQLException sqlEx = (SQLException) ex;
                        assertThat(sqlEx.getSQLState()).isEqualTo("42501");
                        assertThat(sqlEx.getMessage()).containsAnyOf("permission denied", "must be owner");
                    });

            assertThatThrownBy(() -> st.execute("TRUNCATE identity.role_check_probe"))
                    .isInstanceOf(SQLException.class)
                    .satisfies(ex -> {
                        SQLException sqlEx = (SQLException) ex;
                        assertThat(sqlEx.getSQLState()).isEqualTo("42501");
                        assertThat(sqlEx.getMessage()).containsAnyOf("permission denied", "must be owner");
                    });
        } finally {
            try (Connection migrator = DriverManager.getConnection(jdbcUrl, "identity_migrator", MIG_PASS);
                 Statement st = migrator.createStatement()) {
                st.execute("DROP TABLE IF EXISTS identity.role_check_probe");
            }
        }
    }
}

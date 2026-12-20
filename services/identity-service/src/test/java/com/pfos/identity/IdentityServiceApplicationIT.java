package com.pfos.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pfos.common.test.FinanceArchRules;
import com.pfos.common.test.PostgresFixture;
import com.pfos.identity.support.IdentityTestSecrets;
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

    @LocalManagementPort
    private int managementPort;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @DynamicPropertySource
    static void configureDatasource(DynamicPropertyRegistry registry) throws Exception {
        IdentityTestSecrets.registerDatasourceAndSecrets(registry);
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
        try (Connection migrator = DriverManager.getConnection(jdbcUrl, "identity_migrator", IdentityTestSecrets.MIG_PASS);
             Statement st = migrator.createStatement()) {
            st.execute("CREATE TABLE IF NOT EXISTS identity.role_check_probe (id INTEGER PRIMARY KEY)");
        }

        try (Connection svc = DriverManager.getConnection(jdbcUrl, "identity_svc", IdentityTestSecrets.APP_PASS);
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
            try (Connection migrator = DriverManager.getConnection(jdbcUrl, "identity_migrator", IdentityTestSecrets.MIG_PASS);
                 Statement st = migrator.createStatement()) {
                st.execute("DROP TABLE IF EXISTS identity.role_check_probe");
            }
        }
    }
}

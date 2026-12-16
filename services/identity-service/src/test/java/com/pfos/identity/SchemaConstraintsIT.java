package com.pfos.identity;

import com.pfos.common.test.PostgresFixture;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pfos.identity.security.SecurityEventCommand;
import com.pfos.identity.security.SecurityEventRecorder;
import com.pfos.identity.security.SecurityEventResult;
import com.pfos.identity.security.SecurityEventType;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.Map;

@SpringBootTest(webEnvironment =  SpringBootTest.WebEnvironment.RANDOM_PORT)
public class SchemaConstraintsIT {
    private static final String APP_PASS = "svc_test_pw";
    private static final String MIG_PASS = "mig_test_pw";
    private static final String TEST_PEPPER = "dGVzdC1wZXBwZXItMzItYnl0ZXMtZm9yLXBwby03LXZhbGlkYXRpb24";

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @Autowired
    private SecurityEventRecorder securityEventRecorder;

    @Autowired
    private DataSource dataSource;

    @DynamicPropertySource
    static void configureDataSource(DynamicPropertyRegistry registry) throws Exception {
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
        registry.add("pfos.identity.pii-pepper", () -> TEST_PEPPER);
        registry.add("management.server.port", () -> "0");

    }

    @Test
    void v1MigrationCreatesNineTablesAndRevalidatesCleanly(){
        List<String> tables = jdbcTemplate.queryForList(
            """
            SELECT tablename
            FROM pg_tables
            WHERE schemaname = 'identity'
              AND tablename <> 'flyway_schema_history'
            ORDER BY tablename
            """,
            String.class);
        assertThat(tables).containsExactly(
            "audit_log",
            "bootstrap_token",
            "external_identity",
            "local_credential",
            "recovery_code",
            "security_event",
            "signing_key",
            "user_preferences",
            "users"
        );

        String jdbcUrl = PostgresFixture.instance().getJdbcUrl()+"&currentSchema=identity";
        Flyway flyway = Flyway.configure()
            .dataSource(jdbcUrl, "identity_migrator", MIG_PASS)
            .schemas("identity")
            .defaultSchema("identity")
            .locations("classpath:db/migration")
            .load();
        flyway.validate();
    }

    @Test
    void singleOwnerPartialUniqueIndexRejectsSecondOwner() {
        jdbcTemplate.update(
            "INSERT INTO identity.users (id, display_name, is_owner) VALUES ('usr_owner_1', 'Owner 1', TRUE)");
        try {
            assertThatThrownBy(() -> jdbcTemplate.update(
                "INSERT INTO identity.users (id, display_name, is_owner) VALUES ('usr_owner_2', 'Owner 2', TRUE)"))
                .isInstanceOf(DataIntegrityViolationException.class);
        } finally {
            jdbcTemplate.update("DELETE FROM identity.users WHERE id IN ('usr_owner_1', 'usr_owner_2')");
        }
    }

    @Test
    void singleActiveSigningKeyPartialUniqueIndexRejectsSecondActiveKey() {
        jdbcTemplate.update(
            """
            INSERT INTO identity.signing_key (kid, alg, public_jwk, private_key_enc, kek_id, status)
            VALUES ('kid_1', 'ES256', '{"kty":"EC"}'::jsonb, '\\x0102', 'kek-1', 'ACTIVE'),
                   ('kid_retiring', 'ES256', '{"kty":"EC"}'::jsonb, '\\x0102', 'kek-1', 'RETIRING')
            """);
        try {
            assertThatThrownBy(() -> jdbcTemplate.update(
                """
                INSERT INTO identity.signing_key (kid, alg, public_jwk, private_key_enc, kek_id, status)
                VALUES ('kid_2', 'ES256', '{"kty":"EC"}'::jsonb, '\\x0102', 'kek-1', 'ACTIVE')
                """))
                .isInstanceOf(DataIntegrityViolationException.class);
        } finally {
            jdbcTemplate.update("DELETE FROM identity.signing_key WHERE kid IN ('kid_1', 'kid_retiring', 'kid_2')");
        }
    }

    @Test
    void securityEventAndAuditLogAreAppendOnlyForRuntimeRole() throws Exception {
        String eventId = securityEventRecorder.record(new SecurityEventCommand(
            null,
            SecurityEventType.BOOTSTRAP_ARMED,
            SecurityEventResult.SUCCESS,
            null,
            "127.0.0.1",
            "PFOS-Test-Agent/1.0"));

        jdbcTemplate.update(
            """
            INSERT INTO identity.audit_log (id, entity, entity_id, action, diff, actor)
            VALUES ('aud_test_1', 'bootstrap_token', '1', 'ARM', '{"armed":true}'::jsonb, 'system')
            """);

        try (Connection conn = dataSource.getConnection();
             Statement st = conn.createStatement()) {
            assertThatThrownBy(() -> st.execute(
                "UPDATE identity.security_event SET reason_code = 'TAMPERED' WHERE id = '" + eventId + "'"))
                .isInstanceOf(SQLException.class)
                .satisfies(ex -> assertThat(((SQLException) ex).getSQLState()).isEqualTo("42501"));

            assertThatThrownBy(() -> st.execute(
                "DELETE FROM identity.security_event WHERE id = '" + eventId + "'"))
                .isInstanceOf(SQLException.class)
                .satisfies(ex -> assertThat(((SQLException) ex).getSQLState()).isEqualTo("42501"));

            assertThatThrownBy(() -> st.execute(
                "UPDATE identity.audit_log SET action = 'TAMPERED' WHERE id = 'aud_test_1'"))
                .isInstanceOf(SQLException.class)
                .satisfies(ex -> assertThat(((SQLException) ex).getSQLState()).isEqualTo("42501"));
        }
    }

    @Test
    void recorderPersistsFailureEventDespiteOuterRollbackAndHashesPii() {
        String rawIp = "203.0.113.42";
        String rawUa = "Mozilla/5.0 TestBrowser";

        String eventId = transactionTemplate.execute(status -> {
            String recordedId = securityEventRecorder.record(new SecurityEventCommand(
                null,
                SecurityEventType.LOGIN_FAILED,
                SecurityEventResult.FAILURE,
                "INVALID_PASSPHRASE",
                rawIp,
                rawUa));
            status.setRollbackOnly();
            return recordedId;
        });

        Map<String, Object> row = jdbcTemplate.queryForMap(
            "SELECT type, result, reason_code, ip_hash, user_agent_hash FROM identity.security_event WHERE id = ?",
            eventId);

        assertThat(row.get("type")).isEqualTo("LOGIN_FAILED");
        assertThat(row.get("result")).isEqualTo("FAILURE");
        assertThat(row.get("reason_code")).isEqualTo("INVALID_PASSPHRASE");

        byte[] ipHash = (byte[]) row.get("ip_hash");
        byte[] uaHash = (byte[]) row.get("user_agent_hash");
        assertThat(ipHash).hasSize(32).isNotEqualTo(rawIp.getBytes());
        assertThat(uaHash).hasSize(32).isNotEqualTo(rawUa.getBytes());
    }
}

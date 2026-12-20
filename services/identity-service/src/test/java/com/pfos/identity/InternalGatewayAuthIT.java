package com.pfos.identity;

import com.pfos.common.api.ApiResponse;
import com.pfos.common.id.PrefixedUlid;
import com.pfos.common.test.ApiEnvelopeAssertions;
import com.pfos.common.test.JwtTestTokens;
import com.pfos.common.test.PostgresFixture;
import com.pfos.common.web.ApiResponses;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.Authentication;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(InternalGatewayAuthIT.SecurityProbeController.class)
public class InternalGatewayAuthIT {
    private static final String APP_PASS = "svc_test_pw";
    private static final String MIG_PASS = "mig_test_pw";
    private static final String GATEWAY_SECRET = "test-gateway-client-secret-32bytes";
    private static final JwtTestTokens TOKENS = new JwtTestTokens();
    private static final String OWNER_ID = PrefixedUlid.generate("usr");

    @LocalServerPort
    private int port;

    @TestConfiguration(proxyBeanMethods = false)
    @RestController
    static class SecurityProbeController{
        private final ApiResponses responses;


        SecurityProbeController(ApiResponses responses) {
            this.responses = responses;
        }

        @GetMapping("/internal/v1/auth-probe")
        public ApiResponse<Map<String, String>> internalProbe(Authentication authentication) {
            return responses.ok(Map.of("principal", authentication.getName()));
        }

        @GetMapping("/api/v1/auth-probe")
        public ApiResponse<Map<String, String>> apiProbe(Authentication authentication) {
            return responses.ok(Map.of("principal", authentication.getName()));
        }

    }

    @DynamicPropertySource
    static void configure(DynamicPropertyRegistry registry) throws Exception{
        var pg = PostgresFixture.instance();
        try(Connection conn = DriverManager.getConnection(pg.getJdbcUrl(), pg.getUsername(), pg.getPassword());
            Statement st = conn.createStatement()
        ){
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
        registry.add("pfos.identity.gateway-client-secret", () -> GATEWAY_SECRET);
        registry.add("pfos.security.jwks-uri", TOKENS::jwksUri);
    }

    @AfterAll
    static void closeTokens(){
        TOKENS.close();
    }

    private String baseUrl(){
        return "http://127.0.0.1:"+port;
    }

    @Test
    void rejectsUnauthenticatedAndWrongBasicCredentialsWith401Envelope(){
        ApiEnvelopeAssertions.assertErrorEnvelope(
            given().baseUri(baseUrl()).get("/internal/v1/auth-probe"), 401, "AUTH_TOKEN_INVALID"
        );

        ApiEnvelopeAssertions.assertErrorEnvelope(
            given().baseUri(baseUrl())
                .auth().preemptive().basic("gateway","wrong-secret")
                .get("/internal/v1/auth-probe"), 401, "AUTH_TOKEN_INVALID"
        );

        ApiEnvelopeAssertions.assertErrorEnvelope(
            given().baseUri(baseUrl())
                .auth().preemptive().basic("not-gateway", GATEWAY_SECRET)
                .get("/internal/v1/auth-probe"),
            401,
            "AUTH_TOKEN_INVALID");
    }

    @Test
    void rejectsJwtPrincipalOnInternalRoutesWith403Envelope(){
        String validJwt = TOKENS.mintEs256(
            OWNER_ID,
            "pfos-identity",
            List.of("identity-service"),
            Instant.now().plus(5, ChronoUnit.MINUTES)
        );

        ApiEnvelopeAssertions.assertErrorEnvelope(given().baseUri(baseUrl()).auth().oauth2(validJwt).get("/internal/v1/auth-probe"), 403,
            "ACCESS_DENIED");

        String expiredJWT = TOKENS.mintEs256(OWNER_ID, "pfos-identity", List.of("identity-service"), Instant.now().minus(5, ChronoUnit.MINUTES));

        ApiEnvelopeAssertions.assertErrorEnvelope(
            given().baseUri(baseUrl()).auth().oauth2(expiredJWT).get("/internal/v1/auth-probe"),
            401,
            "AUTH_TOKEN_EXPIRED");
    }

    @Test
    void allowsGatewayBasicOnlyOnInternalRoutesAndIsolatesApiRoutesForJwt() {
        var internalOk = ApiEnvelopeAssertions.assertSuccessEnvelope(
            given().baseUri(baseUrl())
                .auth().preemptive().basic("gateway", GATEWAY_SECRET)
                .get("/internal/v1/auth-probe"),
            200);
        assertThat(internalOk.getString("data.principal")).isEqualTo("gateway");

        ApiEnvelopeAssertions.assertErrorEnvelope(
            given().baseUri(baseUrl())
                .auth().preemptive().basic("gateway", GATEWAY_SECRET)
                .get("/api/v1/auth-probe"),
            401,
            "AUTH_TOKEN_INVALID");

        String validJwt = TOKENS.mintEs256(
            OWNER_ID,
            "pfos-identity",
            List.of("identity-service"),
            Instant.now().plus(5, ChronoUnit.MINUTES));

        var apiOk = ApiEnvelopeAssertions.assertSuccessEnvelope(
            given().baseUri(baseUrl()).auth().oauth2(validJwt).get("/api/v1/auth-probe"),
            200);
        assertThat(apiOk.getString("data.principal")).isEqualTo(OWNER_ID);
    }
}

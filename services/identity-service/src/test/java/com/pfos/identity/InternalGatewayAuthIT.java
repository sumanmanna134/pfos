package com.pfos.identity;

import com.pfos.common.api.ApiResponse;
import com.pfos.common.id.PrefixedUlid;
import com.pfos.common.test.ApiEnvelopeAssertions;
import com.pfos.common.test.JwtTestTokens;
import com.pfos.common.web.ApiResponses;
import com.pfos.identity.support.IdentityTestSecrets;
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

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(InternalGatewayAuthIT.SecurityProbeController.class)
public class InternalGatewayAuthIT {
    private static final String GATEWAY_SECRET = IdentityTestSecrets.GATEWAY_SECRET;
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
    static void configure(DynamicPropertyRegistry registry) throws Exception {
        IdentityTestSecrets.registerDatasourceAndSecrets(registry);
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
        var internalResponse = given().baseUri(baseUrl())
                .auth().preemptive().basic("gateway", GATEWAY_SECRET)
                .get("/internal/v1/auth-probe");
        var internalOk = ApiEnvelopeAssertions.assertSuccessEnvelope(internalResponse, 200);
        assertThat(internalOk.getString("data.principal")).isEqualTo("gateway");
        assertThat(internalResponse.header("Cache-Control")).contains("no-store");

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

    @Test
    void jwksRouteAllowsUnauthenticatedGetAndRejectsPost() {
        // TODO(A-05): tighten to isEqualTo(200) once JwksController lands in PPO-9.
        int jwksGetStatus = given().baseUri(baseUrl())
                .get("/internal/.well-known/jwks.json")
                .statusCode();
        assertThat(jwksGetStatus).isIn(200, 404);

        ApiEnvelopeAssertions.assertErrorEnvelope(
                given().baseUri(baseUrl()).post("/internal/.well-known/jwks.json"),
                401,
                "AUTH_TOKEN_INVALID");
    }
}

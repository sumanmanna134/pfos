package com.pfos.common.demo;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import com.pfos.common.id.PrefixedUlid;
import com.pfos.common.test.ApiEnvelopeAssertions;
import com.pfos.common.test.JwtTestTokens;
import com.pfos.common.test.LogCaptureExtension;
import com.pfos.common.test.PostgresFixture;
import io.restassured.http.ContentType;
import io.restassured.response.Response;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class DemoSecurityAndLoggingIT {

    static final JwtTestTokens TOKENS = new JwtTestTokens();
    static final String OWNER = PrefixedUlid.generate("usr");

    @RegisterExtension
    final LogCaptureExtension logs = new LogCaptureExtension();

    @LocalServerPort
    int port;

    @DynamicPropertySource
    static void configure(DynamicPropertyRegistry registry) {
        PostgresFixture.registerProperties(registry);
        registry.add("pfos.security.jwks-uri", TOKENS::jwksUri);
    }

    @AfterAll
    static void closeTokens() {
        TOKENS.close();
    }

    private String baseUrl() {
        return "http://127.0.0.1:" + port;
    }

    @Test
    void enforcesJwtAcceptanceMatrix() {
        String expired = TOKENS.mintEs256(OWNER, "pfos-identity", List.of("common-demo-service"),
                Instant.now().minus(5, ChronoUnit.MINUTES));
        String hs256 = TOKENS.mintHs256(OWNER, "pfos-identity", List.of("common-demo-service"),
                Instant.now().plus(5, ChronoUnit.MINUTES));
        String algNone = TOKENS.mintAlgNone(OWNER, "pfos-identity", List.of("common-demo-service"),
                Instant.now().plus(5, ChronoUnit.MINUTES));
        String badIssuer = TOKENS.mintEs256(OWNER, "evil-issuer", List.of("common-demo-service"),
                Instant.now().plus(5, ChronoUnit.MINUTES));
        String badAudience = TOKENS.mintEs256(OWNER, "pfos-identity", List.of("other-service"),
                Instant.now().plus(5, ChronoUnit.MINUTES));

        ApiEnvelopeAssertions.assertErrorEnvelope(
                given().baseUri(baseUrl()).auth().oauth2(expired).get("/v1/widgets/wdg_000"), 401, "AUTH_TOKEN_EXPIRED");
        for (String bad : List.of(hs256, algNone, badIssuer, badAudience)) {
            ApiEnvelopeAssertions.assertErrorEnvelope(
                    given().baseUri(baseUrl()).auth().oauth2(bad).get("/v1/widgets/wdg_000"), 401, "AUTH_TOKEN_INVALID");
        }
    }

    @Test
    void logsCarryMdcFieldsAndNeverLeakSensitiveData() {
        String valid = TOKENS.mintEs256(OWNER, "pfos-identity", List.of("common-demo-service"),
                Instant.now().plus(5, ChronoUnit.MINUTES));
        String secretCanary = "998877665544";
        Response resp = given().baseUri(baseUrl())
                .auth().oauth2(valid)
                .header("Idempotency-Key", "log-" + PrefixedUlid.generate("req"))
                .contentType(ContentType.JSON)
                .body("""
                        {"name":"logged","price":{"amount":"42.00","currency":"INR"},"secretAccount":"998877665544"}
                        """)
                .post("/v1/widgets");
        ApiEnvelopeAssertions.assertSuccessEnvelope(resp, 201);

        var widgetLogs = logs.events().stream()
                .filter(e -> e.getFormattedMessage().contains("Creating widget"))
                .toList();
        assertThat(widgetLogs).isNotEmpty();
        widgetLogs.forEach(event -> {
            assertThat(event.getFormattedMessage()).doesNotContain(secretCanary).contains("XXXX5544");
            assertThat(event.getMDCPropertyMap()).containsKeys("requestId", "correlationId");
        });
    }
}

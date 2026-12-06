package com.pfos.common.demo;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import com.pfos.common.id.PrefixedUlid;
import com.pfos.common.test.AbstractContractTest;
import com.pfos.common.test.ApiEnvelopeAssertions;
import com.pfos.common.test.JwtTestTokens;
import com.pfos.common.test.PostgresFixture;
import io.restassured.http.ContentType;
import io.restassured.response.Response;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class DemoContractIT extends AbstractContractTest {

    static final JwtTestTokens TOKENS = new JwtTestTokens();
    static final String OWNER_A = PrefixedUlid.generate("usr");
    static final String OWNER_B = PrefixedUlid.generate("usr");

    private String createdId;

    @DynamicPropertySource
    static void configure(DynamicPropertyRegistry registry) {
        PostgresFixture.registerProperties(registry);
        registry.add("pfos.security.jwks-uri", TOKENS::jwksUri);
    }

    @AfterAll
    static void stopJwks() {
        TOKENS.close();
    }

    @BeforeEach
    void seedWidget() {
        if (createdId == null) {
            Response resp = given().baseUri(baseUrl())
                    .auth().oauth2(validBearerToken())
                    .header("Idempotency-Key", "seed-" + PrefixedUlid.generate("req"))
                    .contentType(ContentType.JSON)
                    .body("""
                            {"name":"starter","price":{"amount":"1250.00","currency":"INR"},"secretAccount":"123456789012"}
                            """)
                    .post("/v1/widgets");
            createdId = ApiEnvelopeAssertions.assertSuccessEnvelope(resp, 201).getString("data.id");
        }
    }

    @Override
    protected String protectedCollectionPath() {
        return "/v1/widgets";
    }

    @Override
    protected String protectedItemPath(String id) {
        return "/v1/widgets/" + id;
    }

    @Override
    protected String validBearerToken() {
        return TOKENS.mintEs256(OWNER_A, "pfos-identity", List.of("common-demo-service"),
                Instant.now().plus(5, ChronoUnit.MINUTES));
    }

    @Override
    protected String foreignOwnerBearerToken() {
        return TOKENS.mintEs256(OWNER_B, "pfos-identity", List.of("common-demo-service"),
                Instant.now().plus(5, ChronoUnit.MINUTES));
    }

    @Override
    protected String ownedExistingId() {
        return createdId;
    }

    @Test
    void rejectsNumericMoneyUnknownPropertyAndLogsNoLeakOn500() {
        Response numericAmount = given().baseUri(baseUrl())
                .auth().oauth2(validBearerToken())
                .header("Idempotency-Key", "num-money-" + PrefixedUlid.generate("req"))
                .contentType(ContentType.JSON)
                .body("""
                        {"name":"w","price":{"amount":1250.00,"currency":"INR"}}
                        """)
                .post("/v1/widgets");
        ApiEnvelopeAssertions.assertErrorEnvelope(numericAmount, 400, "VALIDATION_FAILED");

        Response unknownField = given().baseUri(baseUrl())
                .auth().oauth2(validBearerToken())
                .header("Idempotency-Key", "unknown-prop-" + PrefixedUlid.generate("req"))
                .contentType(ContentType.JSON)
                .body("""
                        {"name":"w","ammount":"12","price":{"amount":"12.00","currency":"INR"}}
                        """)
                .post("/v1/widgets");
        ApiEnvelopeAssertions.assertErrorEnvelope(unknownField, 400, "REQUEST_MALFORMED");

        Response boom = given().baseUri(baseUrl())
                .auth().oauth2(validBearerToken())
                .get("/v1/boom");
        ApiEnvelopeAssertions.assertErrorEnvelope(boom, 500, "INTERNAL_SERVER_ERROR");
        assertThat(boom.asString()).doesNotContain("secret_table");
    }

    @Test
    void sanitizesJunkCorrelationIdAndSetsNoStore() {
        Response resp = given().baseUri(baseUrl())
                .auth().oauth2(validBearerToken())
                .header("X-Correlation-Id", "invalid FAKE_LOG")
                .get("/v1/widgets/" + createdId);
        ApiEnvelopeAssertions.assertSuccessEnvelope(resp, 200);
        assertThat(resp.header("X-Correlation-Id")).doesNotContain("FAKE_LOG");
        assertThat(resp.header("Cache-Control")).contains("no-store");
    }

    @Test
    void openApiDocsIncludeApiResponseEnvelope() {
        Response docs = given().baseUri(baseUrl()).get("/v3/api-docs");
        assertThat(docs.statusCode()).isEqualTo(200);
        assertThat(docs.asString()).contains("ApiResponseWidgetView");
    }

    @Test
    void mapsValidationDetailsAndHttpErrors() {
        Response invalid = given().baseUri(baseUrl())
                .auth().oauth2(validBearerToken())
                .header("Idempotency-Key", "val-" + PrefixedUlid.generate("req"))
                .contentType(ContentType.JSON)
                .body("""
                        {"name":"","price":{"amount":"10.00","currency":"INR"}}
                        """)
                .post("/v1/widgets");
        var details = ApiEnvelopeAssertions.assertErrorEnvelope(invalid, 400, "VALIDATION_FAILED");
        assertThat(details.getList("error.details.code", String.class)).contains("NOT_BLANK");

        Response methodNotAllowed = given().baseUri(baseUrl())
                .auth().oauth2(validBearerToken())
                .delete("/v1/widgets");
        ApiEnvelopeAssertions.assertErrorEnvelope(methodNotAllowed, 405, "METHOD_NOT_ALLOWED");

        Response unsupportedMedia = given().baseUri(baseUrl())
                .auth().oauth2(validBearerToken())
                .header("Idempotency-Key", "media-" + PrefixedUlid.generate("req"))
                .contentType(ContentType.TEXT)
                .body("plain")
                .post("/v1/widgets");
        ApiEnvelopeAssertions.assertErrorEnvelope(unsupportedMedia, 415, "MEDIA_TYPE_NOT_SUPPORTED");
    }
}

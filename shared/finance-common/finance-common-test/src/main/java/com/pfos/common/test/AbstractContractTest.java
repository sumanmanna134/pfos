package com.pfos.common.test;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import com.pfos.common.context.RequestContext;
import io.restassured.http.ContentType;
import io.restassured.response.Response;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.web.server.LocalServerPort;

public abstract class AbstractContractTest {

    @LocalServerPort
    protected int port;

    protected abstract String protectedCollectionPath();

    protected abstract String protectedItemPath(String id);

    protected abstract String validBearerToken();

    protected abstract String foreignOwnerBearerToken();

    protected abstract String ownedExistingId();

    protected String baseUrl() {
        return "http://127.0.0.1:" + port;
    }

    @Test
    void rejectsMissingTokenWith401Envelope() {
        Response resp = given().baseUri(baseUrl()).get(protectedCollectionPath());
        ApiEnvelopeAssertions.assertErrorEnvelope(resp, 401, "AUTH_TOKEN_INVALID");
    }

    @Test
    void returns404ForForeignOwnerOrMalformedId() {
        Response foreign = given().baseUri(baseUrl())
                .auth().oauth2(foreignOwnerBearerToken())
                .get(protectedItemPath(ownedExistingId()));
        ApiEnvelopeAssertions.assertErrorEnvelope(foreign, 404, "RESOURCE_NOT_FOUND");

        Response malformed = given().baseUri(baseUrl())
                .auth().oauth2(validBearerToken())
                .get(protectedItemPath("bad-id"));
        ApiEnvelopeAssertions.assertErrorEnvelope(malformed, 404, "RESOURCE_NOT_FOUND");
    }

    @Test
    void rejectsMalformedJsonAndEchoesCorrelationId() {
        String corrId = RequestContext.newCorrelationId();
        Response resp = given().baseUri(baseUrl())
                .auth().oauth2(validBearerToken())
                .header("X-Correlation-Id", corrId)
                .header("Idempotency-Key", "contract-malformed-json")
                .contentType(ContentType.JSON)
                .body("{broken-json")
                .post(protectedCollectionPath());
        ApiEnvelopeAssertions.assertErrorEnvelope(resp, 400, "REQUEST_MALFORMED");
        assertThat(resp.header("X-Correlation-Id")).isEqualTo(corrId);
    }
}

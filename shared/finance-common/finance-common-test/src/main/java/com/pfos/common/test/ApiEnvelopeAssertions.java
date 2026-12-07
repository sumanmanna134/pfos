package com.pfos.common.test;

import static org.assertj.core.api.Assertions.assertThat;

import io.restassured.path.json.JsonPath;
import io.restassured.response.Response;
import java.util.List;

public final class ApiEnvelopeAssertions {

    private static final List<String> FORBIDDEN_LEAK_FRAGMENTS = List.of(
            "Exception:", "at com.pfos.", "SELECT ", "INSERT ", "UPDATE ", "jdbc:postgresql");

    private ApiEnvelopeAssertions() {
    }

    public static JsonPath assertSuccessEnvelope(Response response, int expectedStatus) {
        assertThat(response.statusCode()).isEqualTo(expectedStatus);
        JsonPath jp = response.jsonPath();
        assertThat(jp.getBoolean("success")).isTrue();
        assertThat((Object) jp.get("error")).isNull();
        assertThat(jp.getString("meta.requestId")).startsWith("req_");
        assertThat(jp.getString("meta.correlationId")).isNotBlank();
        assertThat(jp.getString("meta.timestamp")).isNotBlank();
        assertThat(jp.getString("meta.version")).isNotBlank();
        return jp;
    }

    public static JsonPath assertErrorEnvelope(Response response, int expectedStatus, String expectedCode) {
        assertThat(response.statusCode()).isEqualTo(expectedStatus);
        String raw = response.asString();
        for (String leak : FORBIDDEN_LEAK_FRAGMENTS) {
            assertThat(raw).doesNotContain(leak);
        }
        JsonPath jp = response.jsonPath();
        assertThat(jp.getBoolean("success")).isFalse();
        assertThat((Object) jp.get("data")).isNull();
        assertThat(jp.getString("error.code")).isEqualTo(expectedCode);
        assertThat(jp.getString("error.message")).isNotBlank();
        assertThat(jp.getString("meta.requestId")).startsWith("req_");
        assertThat(jp.getString("meta.correlationId")).isNotBlank();
        return jp;
    }
}

package com.pfos.common.demo;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import com.pfos.common.id.PrefixedUlid;
import com.pfos.common.test.ApiEnvelopeAssertions;
import com.pfos.common.test.JwtTestTokens;
import com.pfos.common.test.PostgresFixture;
import io.restassured.http.ContentType;
import io.restassured.response.Response;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class DemoIdempotencyIT {

    static final JwtTestTokens TOKENS = new JwtTestTokens();
    static final String OWNER = PrefixedUlid.generate("usr");

    @LocalServerPort
    int port;

    @Autowired
    JdbcTemplate jdbc;

    @DynamicPropertySource
    static void configure(DynamicPropertyRegistry registry) {
        PostgresFixture.registerProperties(registry);
        registry.add("pfos.security.jwks-uri", TOKENS::jwksUri);
        registry.add("pfos.idempotency.lock-timeout", () -> "200ms");
    }

    @AfterAll
    static void closeTokens() {
        TOKENS.close();
    }

    private String baseUrl() {
        return "http://127.0.0.1:" + port;
    }

    private String token() {
        return TOKENS.mintEs256(OWNER, "pfos-identity", List.of("common-demo-service"),
                Instant.now().plus(5, ChronoUnit.MINUTES));
    }

    @Test
    void replaysSameKeyAndRejectsDifferentPayload() {
        String key = "idem-" + PrefixedUlid.generate("req");
        String body1 = """
                {"name":"alpha","price":{"amount":"100.00","currency":"INR"}}
                """;
        Response first = given().baseUri(baseUrl())
                .auth().oauth2(token())
                .header("Idempotency-Key", key)
                .contentType(ContentType.JSON)
                .body(body1)
                .post("/v1/widgets");
        String id1 = ApiEnvelopeAssertions.assertSuccessEnvelope(first, 201).getString("data.id");

        Response replay = given().baseUri(baseUrl())
                .auth().oauth2(token())
                .header("Idempotency-Key", key)
                .contentType(ContentType.JSON)
                .body(body1)
                .post("/v1/widgets");
        assertThat(replay.header("Idempotent-Replayed")).isEqualTo("true");
        assertThat(ApiEnvelopeAssertions.assertSuccessEnvelope(replay, 201).getString("data.id")).isEqualTo(id1);

        Response reused = given().baseUri(baseUrl())
                .auth().oauth2(token())
                .header("Idempotency-Key", key)
                .contentType(ContentType.JSON)
                .body("""
                        {"name":"beta","price":{"amount":"100.00","currency":"INR"}}
                        """)
                .post("/v1/widgets");
        ApiEnvelopeAssertions.assertErrorEnvelope(reused, 422, "IDEMPOTENCY_KEY_REUSED");
    }

    @Test
    void concurrency20RequestsCreatesExactlyOneBusinessRow() throws Exception {
        String key = "conc-" + PrefixedUlid.generate("req");
        String body = """
                {"name":"concurrent-widget","price":{"amount":"50.00","currency":"INR"}}
                """;
        ExecutorService pool = Executors.newFixedThreadPool(20);
        try {
            List<Callable<Response>> tasks = java.util.Collections.nCopies(20, () -> given().baseUri(baseUrl())
                    .auth().oauth2(token())
                    .header("Idempotency-Key", key)
                    .contentType(ContentType.JSON)
                    .body(body)
                    .post("/v1/widgets"));
            List<Future<Response>> futures = pool.invokeAll(tasks);
            long createdCount = 0;
            for (Future<Response> f : futures) {
                Response r = f.get();
                assertThat(r.statusCode()).isIn(201, 409);
                if (r.statusCode() == 201 && r.header("Idempotent-Replayed") == null) {
                    createdCount++;
                }
            }
            assertThat(createdCount).isEqualTo(1);
            Integer dbCount = jdbc.queryForObject(
                    "SELECT count(*) FROM demo_widget WHERE name = 'concurrent-widget'", Integer.class);
            assertThat(dbCount).isEqualTo(1);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void stores4xxAndRollsBack5xxSoRetrySucceeds() {
        String k422 = "err422-" + PrefixedUlid.generate("req");
        String body422 = """
                {"name":"fail-422","price":{"amount":"10.00","currency":"INR"}}
                """;
        Response r1 = given().baseUri(baseUrl()).auth().oauth2(token()).header("Idempotency-Key", k422)
                .contentType(ContentType.JSON).body(body422).post("/v1/widgets");
        ApiEnvelopeAssertions.assertErrorEnvelope(r1, 422, "CURRENCY_MISMATCH");

        Response r2 = given().baseUri(baseUrl()).auth().oauth2(token()).header("Idempotency-Key", k422)
                .contentType(ContentType.JSON).body(body422).post("/v1/widgets");
        assertThat(r2.header("Idempotent-Replayed")).isEqualTo("true");
        ApiEnvelopeAssertions.assertErrorEnvelope(r2, 422, "CURRENCY_MISMATCH");

        String k500 = "err500-" + PrefixedUlid.generate("req");
        Response r500 = given().baseUri(baseUrl()).auth().oauth2(token()).header("Idempotency-Key", k500)
                .contentType(ContentType.JSON)
                .body("""
                        {"name":"fail-500","price":{"amount":"10.00","currency":"INR"}}
                        """)
                .post("/v1/widgets");
        ApiEnvelopeAssertions.assertErrorEnvelope(r500, 500, "INTERNAL_SERVER_ERROR");

        Integer rowsAfter500 = jdbc.queryForObject(
                "SELECT count(*) FROM demo_widget WHERE name = 'fail-500'", Integer.class);
        assertThat(rowsAfter500).isEqualTo(0);

        Response missingKey = given().baseUri(baseUrl()).auth().oauth2(token())
                .contentType(ContentType.JSON).body(body422).post("/v1/widgets");
        ApiEnvelopeAssertions.assertErrorEnvelope(missingKey, 400, "IDEMPOTENCY_KEY_REQUIRED");

        Response badKeyChars = given().baseUri(baseUrl()).auth().oauth2(token())
                .header("Idempotency-Key", "bad key!")
                .contentType(ContentType.JSON).body(body422).post("/v1/widgets");
        ApiEnvelopeAssertions.assertErrorEnvelope(badKeyChars, 400, "IDEMPOTENCY_KEY_REQUIRED");

        // I1: ensure completed rows (response_status != 0) cannot be overwritten
        Integer statusBefore = jdbc.queryForObject(
                "SELECT response_status FROM idempotency_record WHERE idem_key = ?", Integer.class, k422);
        assertThat(statusBefore).isEqualTo(422);
        int overwritten = jdbc.update(
                "UPDATE idempotency_record SET response_status = 500 WHERE owner_id = ? AND idem_key = ? AND response_status = 0",
                OWNER, k422);
        assertThat(overwritten).isZero();
    }

    @Test
    void lockTimeoutReturns409InProgressInsteadOf500() throws Exception {
        String key = "lock-" + PrefixedUlid.generate("req");
        String body = """
                {"name":"slow-widget","price":{"amount":"15.00","currency":"INR"}}
                """;
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            CountDownLatch firstStarted = new CountDownLatch(1);
            Future<Response> first = pool.submit(() -> {
                firstStarted.countDown();
                return given().baseUri(baseUrl()).auth().oauth2(token())
                        .header("Idempotency-Key", key)
                        .contentType(ContentType.JSON).body(body)
                        .post("/v1/widgets/slow");
            });
            assertThat(firstStarted.await(2, TimeUnit.SECONDS)).isTrue();
            Thread.sleep(150L);
            Response second = given().baseUri(baseUrl()).auth().oauth2(token())
                    .header("Idempotency-Key", key)
                    .contentType(ContentType.JSON).body(body)
                    .post("/v1/widgets/slow");
            ApiEnvelopeAssertions.assertErrorEnvelope(second, 409, "REQUEST_IN_PROGRESS");
            ApiEnvelopeAssertions.assertSuccessEnvelope(first.get(10, TimeUnit.SECONDS), 201);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void expiredIdempotencyRecordCanBeClaimedWithDifferentPayload() {
        String key = "expired-" + PrefixedUlid.generate("req");
        jdbc.update(
                "INSERT INTO idempotency_record "
                        + "(owner_id, idem_key, fingerprint, response_status, response_body, location, expires_at) "
                        + "VALUES (?, ?, ?, 201, '{\"data\":{\"id\":\"old\"}}'::jsonb, '/v1/widgets/old', now() - interval '1 hour')",
                OWNER, key, "0".repeat(64));

        Response fresh = given().baseUri(baseUrl()).auth().oauth2(token())
                .header("Idempotency-Key", key)
                .contentType(ContentType.JSON)
                .body("""
                        {"name":"reused-after-expiry","price":{"amount":"99.00","currency":"INR"}}
                        """)
                .post("/v1/widgets");
        ApiEnvelopeAssertions.assertSuccessEnvelope(fresh, 201);
    }
}

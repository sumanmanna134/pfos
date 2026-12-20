package com.pfos.identity;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.ThrowableProxyUtil;
import com.pfos.common.api.ApiResponse;
import com.pfos.common.test.LogCaptureExtension;
import com.pfos.common.web.ApiResponses;
import com.pfos.identity.support.IdentityTestSecrets;
import io.restassured.http.Header;
import io.restassured.response.Response;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.Authentication;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(InternalGatewayAuthLogLeakIT.LeakProbeController.class)
@ExtendWith(OutputCaptureExtension.class)
class InternalGatewayAuthLogLeakIT {

    private static final String CANARY_SECRET = generateCanarySecret();

    @RegisterExtension
    final LogCaptureExtension logs = new LogCaptureExtension();

    @LocalServerPort
    private int port;

    @TestConfiguration(proxyBeanMethods = false)
    @RestController
    static class LeakProbeController {

        private final ApiResponses responses;

        LeakProbeController(ApiResponses responses) {
            this.responses = responses;
        }

        @GetMapping("/internal/v1/leak-probe")
        public ApiResponse<Map<String, String>> leakProbe(Authentication authentication) {
            return responses.ok(Map.of("principal", authentication.getName()));
        }
    }

    @DynamicPropertySource
    static void configure(DynamicPropertyRegistry registry) throws Exception {
        IdentityTestSecrets.registerIdentityDatasource(registry);
        registry.add("pfos.identity.gateway-client-secret", () -> CANARY_SECRET);
        registry.add("pfos.identity.pii-pepper", () -> IdentityTestSecrets.PII_PEPPER);
    }

    @Test
    void gatewaySecretBasicHeaderAndDigestsNeverAppearInLogsOrResponses(CapturedOutput output) throws Exception {
        String baseUrl = "http://127.0.0.1:" + port;

        Response ok = given().baseUri(baseUrl)
                .auth().preemptive().basic("gateway", CANARY_SECRET)
                .get("/internal/v1/leak-probe");
        Response wrongSecret = given().baseUri(baseUrl)
                .auth().preemptive().basic("gateway", "wrong-secret-for-leak-test")
                .get("/internal/v1/leak-probe");
        Response wrongUser = given().baseUri(baseUrl)
                .auth().preemptive().basic("other-caller", CANARY_SECRET)
                .get("/internal/v1/leak-probe");

        assertThat(ok.statusCode()).isEqualTo(200);
        assertThat(wrongSecret.statusCode()).isEqualTo(401);
        assertThat(wrongUser.statusCode()).isEqualTo(401);

        String basicEncoded = Base64.getEncoder()
                .encodeToString(("gateway:" + CANARY_SECRET).getBytes(StandardCharsets.UTF_8));
        byte[] sha256 = MessageDigest.getInstance("SHA-256")
                .digest(CANARY_SECRET.getBytes(StandardCharsets.UTF_8));
        String hexDigest = HexFormat.of().formatHex(sha256);
        String base64Digest = Base64.getEncoder().encodeToString(sha256);

        List<String> forbidden = List.of(CANARY_SECRET, basicEncoded, hexDigest, base64Digest);

        for (ILoggingEvent event : logs.events()) {
            StringBuilder combined = new StringBuilder();
            if (event.getMessage() != null) {
                combined.append(event.getMessage()).append('\n');
            }
            if (event.getFormattedMessage() != null) {
                combined.append(event.getFormattedMessage()).append('\n');
            }
            if (event.getThrowableProxy() != null) {
                if (event.getThrowableProxy().getMessage() != null) {
                    combined.append(event.getThrowableProxy().getMessage()).append('\n');
                }
                combined.append(ThrowableProxyUtil.asString(event.getThrowableProxy()));
            }
            String text = combined.toString();
            for (String secretFragment : forbidden) {
                assertThat(text).doesNotContain(secretFragment);
            }
        }

        String consoleText = output.getAll();
        for (String secretFragment : forbidden) {
            assertThat(consoleText).doesNotContain(secretFragment);
        }

        for (Response resp : List.of(ok, wrongSecret, wrongUser)) {
            assertThat(resp.asString()).satisfies(body -> {
                for (String secretFragment : forbidden) {
                    assertThat(body).doesNotContain(secretFragment);
                }
            });
            for (Header header : resp.getHeaders()) {
                for (String secretFragment : forbidden) {
                    assertThat(header.getValue()).doesNotContain(secretFragment);
                }
            }
        }
    }

    private static String generateCanarySecret() {
        byte[] random = new byte[24];
        new SecureRandom().nextBytes(random);
        return "canary-gw-" + Base64.getUrlEncoder().withoutPadding().encodeToString(random);
    }
}

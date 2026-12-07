package com.pfos.common.idempotency;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pfos.common.error.ApplicationException;
import com.pfos.common.error.CommonErrorCode;
import org.junit.jupiter.api.Test;

class IdempotencyPrimitivesTest {

    @Test
    void idempotencyKeyRestrictsCharactersToSafeSet() {
        assertThat(IdempotencyKey.of(" idem_key-01 ").value()).isEqualTo("idem_key-01");
        for (String bad : new String[]{"has space", "has\nnewline", "has$symbol", "", "a".repeat(65)}) {
            assertThatThrownBy(() -> IdempotencyKey.of(bad))
                    .isInstanceOf(ApplicationException.class)
                    .extracting(ex -> ((ApplicationException) ex).errorCode())
                    .isEqualTo(CommonErrorCode.IDEMPOTENCY_KEY_REQUIRED);
        }
    }

    @Test
    void requestFingerprintIncludesAndNormalizesQueryParameters() {
        String q1 = RequestFingerprint.sign("POST", "/v1/widgets", "b=2&a=1", "{\"x\":1}");
        String q1Reordered = RequestFingerprint.sign("POST", "/v1/widgets", "a=1&b=2", "{\"x\":1}");
        String q2 = RequestFingerprint.sign("POST", "/v1/widgets", "a=1&b=3", "{\"x\":1}");
        String noQuery = RequestFingerprint.sign("POST", "/v1/widgets", "{\"x\":1}");

        assertThat(q1).isEqualTo(q1Reordered);
        assertThat(q1).isNotEqualTo(q2);
        assertThat(q1).isNotEqualTo(noQuery);
    }
}

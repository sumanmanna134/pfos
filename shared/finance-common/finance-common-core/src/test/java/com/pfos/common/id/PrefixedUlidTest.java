package com.pfos.common.id;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pfos.common.error.ApplicationException;
import com.pfos.common.error.CommonErrorCode;
import org.junit.jupiter.api.Test;

class PrefixedUlidTest {

    @Test
    void generatesAndParsesMonotonicPrefixedUlids() {
        String id = PrefixedUlid.generate("txn");
        assertThat(id).startsWith("txn_").hasSize(30);
        assertThat(PrefixedUlid.parse("txn", id)).isEqualTo(id);
        assertThat(PathIds.require("txn", id)).isEqualTo(id);
    }

    @Test
    void rejectsWrongPrefixLowercaseOrBadCrockford() {
        String valid = PrefixedUlid.generate("txn");
        assertThatThrownBy(() -> PrefixedUlid.parse("usr", valid))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> PathIds.require("usr", valid))
                .isInstanceOf(ApplicationException.class)
                .extracting(ex -> ((ApplicationException) ex).errorCode())
                .isEqualTo(CommonErrorCode.RESOURCE_NOT_FOUND);
        assertThat(PrefixedUlid.isValid("txn", null)).isFalse();
        assertThat(PrefixedUlid.isValid("txn", valid.toLowerCase())).isFalse();
        assertThat(PrefixedUlid.isValid("txn", "txn_" + "I".repeat(26))).isFalse();
        assertThat(PrefixedUlid.isValid("txn", "txn_SHORT")).isFalse();
    }
}

package com.pfos.common.masking;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class SensitiveDataMaskerTest {

    private final SensitiveDataMasker masker = new SensitiveDataMasker();

    @Test
    void masksTokensAccountNumbersAndEmails() {
        assertThat(masker.mask("123456789012", Sensitive.Kind.ACCOUNT_NUMBER)).isEqualTo("XXXX9012");
        assertThat(masker.mask("secret-jwt", Sensitive.Kind.TOKEN)).isEqualTo("***");
        assertThat(masker.mask("alice@example.com", Sensitive.Kind.EMAIL)).isEqualTo("a***@example.com");

        String raw = "Authorization Bearer abc.def.ghi acct 987654321012 user bob@bank.in";
        String masked = masker.maskText(raw);
        assertThat(masked).doesNotContain("abc.def.ghi").doesNotContain("987654321012").doesNotContain("bob@bank.in");
        assertThat(masked).contains("Bearer ***").contains("XXXX1012").contains("b***@bank.in");
    }

    @Test
    void masksSpacedAndHyphenatedCardNumbers() {
        assertThat(masker.maskText("card 4111 1111 1111 1111 ok")).isEqualTo("card XXXX1111 ok");
        assertThat(masker.maskText("card 4111-1111-1111-1111 ok")).isEqualTo("card XXXX1111 ok");
        assertThat(masker.mask("4111 1111 1111 1111", Sensitive.Kind.AUTO)).isEqualTo("XXXX1111");
        assertThat(masker.mask("4111-1111-1111-1111", Sensitive.Kind.AUTO)).isEqualTo("XXXX1111");
    }
}

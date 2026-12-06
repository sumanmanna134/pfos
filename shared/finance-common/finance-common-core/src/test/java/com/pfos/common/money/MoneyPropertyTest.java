package com.pfos.common.money;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Currency;
import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;
import org.junit.jupiter.api.Test;

class MoneyPropertyTest {

    private static final Currency INR = Currency.getInstance("INR");
    private static final Currency USD = Currency.getInstance("USD");

    @Property(tries = 1000)
    void additionIsCommutative(@ForAll("safeAmounts") long a, @ForAll("safeAmounts") long b) {
        Money ma = Money.ofMinor(a, INR);
        Money mb = Money.ofMinor(b, INR);
        assertThat(ma.add(mb)).isEqualTo(mb.add(ma));
    }

    @Property(tries = 1000)
    void addThenSubtractIsIdentity(@ForAll("safeAmounts") long a, @ForAll("safeAmounts") long b) {
        Money ma = Money.ofMinor(a, INR);
        Money mb = Money.ofMinor(b, INR);
        assertThat(ma.add(mb).subtract(mb)).isEqualTo(ma);
    }

    @Property(tries = 1000)
    void decimalRoundTripPreservesValue(@ForAll("safeAmounts") long a) {
        Money m = Money.ofMinor(a, INR);
        assertThat(Money.fromDecimal(m.toDecimal(), INR, RoundingMode.UNNECESSARY)).isEqualTo(m);
    }

    @Property(tries = 1000)
    void overflowAndCurrencyMismatchThrow(@ForAll("positiveMinor") long delta) {
        Money max = Money.ofMinor(Long.MAX_VALUE, INR);
        Money inc = Money.ofMinor(delta, INR);
        assertThatThrownBy(() -> max.add(inc)).isInstanceOf(ArithmeticException.class);
        assertThatThrownBy(() -> inc.add(Money.ofMinor(1L, USD))).isInstanceOf(CurrencyMismatchException.class);
    }

    @Property(tries = 1000)
    void excessScaleRejectedAtBoundary(@ForAll("safeAmounts") long base) {
        String tooPrecise = new BigDecimal(base).movePointLeft(2).toPlainString() + "5";
        assertThatThrownBy(() -> Money.fromExactString(tooPrecise, INR))
                .isInstanceOf(InvalidMoneyException.class);
    }

    @Test
    void rejectsNonCanonicalDecimalStrings() {
        for (String bad : new String[]{"1E+3", "+12", " 12 ", "12.", ".50", "abc"}) {
            assertThatThrownBy(() -> Money.fromExactString(bad, INR))
                    .isInstanceOf(InvalidMoneyException.class);
        }
        assertThat(Money.fromExactString("-10.50", INR)).isEqualTo(Money.ofMinor(-1050L, INR));
    }

    @Provide
    Arbitrary<Long> safeAmounts() {
        return Arbitraries.longs().between(-1_000_000_000_000L, 1_000_000_000_000L);
    }

    @Provide
    Arbitrary<Long> positiveMinor() {
        return Arbitraries.longs().between(1L, 1_000_000L);
    }
}

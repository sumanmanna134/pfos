package com.pfos.common.money;

import com.pfos.common.error.CommonErrorCode;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Currency;
import java.util.Objects;
import java.util.regex.Pattern;

public record Money(long amountMinor, Currency currency) {
    private static final Pattern CANONICAL_DECIMAL_PATTERN = Pattern.compile("^-?\\d+(?:\\.\\d+)?$");
    public Money{
        Objects.requireNonNull(currency, "currency");
        if(currency.getDefaultFractionDigits()<0){
            throw new InvalidMoneyException("currency", "CURRENCY_NOT_SUPPORTED", "Currency has no minor units: " + currency.getCurrencyCode());

        }
    }

    public static Money ofMinor(long amountMinor, Currency currency) {
        return new Money(amountMinor, currency);
    }

    public static Money zero(Currency currency){
        return new Money(0L, currency);
    }

    public static Money fromDecimal(BigDecimal amount, Currency currency, RoundingMode roundingMode){
        Objects.requireNonNull(amount, "amount");
        Objects.requireNonNull(currency, "currency");
        Objects.requireNonNull(roundingMode, "roundingMode");
        int digits = requireMinorDigits(currency);
        //adjust the decimal scale
        try{
            long minor = amount.setScale(digits, roundingMode).movePointRight(digits).longValueExact();
            return new Money(minor, currency);
        }catch (ArithmeticException e){
            throw new InvalidMoneyException("amount", "AMOUNT_OVERFLOW", "Monetary Amount out of range");
        }


    }

    public static Money fromExactString(String rawAmount, Currency currency){
        Objects.requireNonNull(currency, "currency");
        if(rawAmount==null || rawAmount.isBlank() || !CANONICAL_DECIMAL_PATTERN.matcher(rawAmount).matches()){
            throw new InvalidMoneyException("amount", "AMOUNT_NOT_A_NUMBER", "Monetary amount must be a canonical decimal string");
        }
        int digits = requireMinorDigits(currency);
        BigDecimal bd;
        try{
            bd = new BigDecimal(rawAmount);

        }catch (NumberFormatException ex){
            throw new InvalidMoneyException("amount", "AMOUNT_NOT_A_NUMBER", "Invalid monetary number");

        }
        if(bd.scale()>digits){
            throw new InvalidMoneyException("amount", "AMOUNT_SCALE_EXCEEDED",
                "Scale " + bd.scale() + " exceeds currency minor digits " + digits);
        }
        try{
            long minor = bd.setScale(digits, RoundingMode.UNNECESSARY)
                .movePointRight(digits)
                .longValueExact();
            return new Money(minor, currency);
        }catch (ArithmeticException e){
            throw new InvalidMoneyException("amount", "AMOUNT_OVERFLOW", "Monetary amount is out of range");
        }
    }

    public Money add(Money other) {
        requireSameCurrency(other);
        return new Money(Math.addExact(this.amountMinor, other.amountMinor()), this.currency);
    }

    public Money subtract(Money other){
        requireSameCurrency(other);
        return new Money(Math.subtractExact(this.amountMinor, other.amountMinor()), this.currency);
    }

    public Money negate(){
        return new Money(Math.negateExact(this.amountMinor), this.currency);
    }

    public BigDecimal toDecimal(){
        return  BigDecimal.valueOf(amountMinor, currency.getDefaultFractionDigits());
    }

    public String toAmountString(){
        return toDecimal().toPlainString();
    }


    private void requireSameCurrency(Money other){
        Objects.requireNonNull(other, "other");
        if(!this.currency.equals(other.currency)){
            throw new CurrencyMismatchException(this.currency, other.currency);
        }
    }

    private static int requireMinorDigits(Currency currency){
        int digits = currency.getDefaultFractionDigits();
        if(digits<0){
            throw new InvalidMoneyException("currency", "CURRENCY_NOT_SUPPORTED", "Currency has no minor units: " + currency.getCurrencyCode());
        }
        return digits;
    }


}

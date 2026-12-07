package com.pfos.common.money;

import com.pfos.common.error.ApplicationException;
import com.pfos.common.error.CommonErrorCode;

import java.util.Currency;

public class CurrencyMismatchException extends ApplicationException {
    public CurrencyMismatchException(Currency expected, Currency actual){
        super(CommonErrorCode.CURRENCY_MISMATCH,
            "Cannot combine "+expected.getCurrencyCode() + " with "+actual.getCurrencyCode());
    }
}

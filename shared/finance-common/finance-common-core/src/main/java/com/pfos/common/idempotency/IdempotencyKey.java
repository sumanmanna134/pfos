package com.pfos.common.idempotency;

import com.pfos.common.error.ApplicationException;
import com.pfos.common.error.CommonErrorCode;
import java.util.regex.Pattern;

public record IdempotencyKey(String value) {
    public static final int MAX_LENGTH = 64;
    private static final Pattern VALID_PATTERN = Pattern.compile("^[A-Za-z0-9_-]{1,64}$");

    public IdempotencyKey{
        if(value==null || !VALID_PATTERN.matcher(value).matches()){
            throw new ApplicationException(CommonErrorCode.IDEMPOTENCY_KEY_REQUIRED);
        }
    }

    public static IdempotencyKey of(String value){
        return new IdempotencyKey(value==null?null:value.trim());
    }

}

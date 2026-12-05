package com.pfos.common.idempotency;

import com.pfos.common.error.ApplicationException;
import com.pfos.common.error.CommonErrorCode;

public record IdempotencyKey(String value) {
    public static final int MAX_LENGTH = 64;
    public IdempotencyKey{
        if(value==null || value.isBlank() || value.length() > MAX_LENGTH){
            throw new ApplicationException(CommonErrorCode.IDEMPOTENCY_KEY_REQUIRED);
        }
    }

    public static IdempotencyKey of(String value){
        return new IdempotencyKey(value==null?null:value.trim());
    }

}

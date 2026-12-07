package com.pfos.common.money;

import com.pfos.common.api.FieldErrorDetail;
import com.pfos.common.error.ApplicationException;
import com.pfos.common.error.CommonErrorCode;
import com.pfos.common.error.ErrorCode;

import java.util.List;

public class InvalidMoneyException extends ApplicationException {

    public InvalidMoneyException(String filed, String detailCode, String message) {
        super(CommonErrorCode.VALIDATION_FAILED, message, List.of(new FieldErrorDetail(filed,detailCode, message )));
    }

}

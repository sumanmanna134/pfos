package com.pfos.common.id;

import com.pfos.common.error.ApplicationException;
import com.pfos.common.error.CommonErrorCode;

public final class PathIds {

    private PathIds() {
    }

    public static String require(String expectedPrefix, String value) {
        if (!PrefixedUlid.isValid(expectedPrefix, value)) {
            throw new ApplicationException(CommonErrorCode.RESOURCE_NOT_FOUND);
        }
        return value;
    }
}

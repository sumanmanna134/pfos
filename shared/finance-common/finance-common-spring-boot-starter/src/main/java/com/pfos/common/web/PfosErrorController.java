package com.pfos.common.web;

import com.pfos.common.api.ApiResponse;
import com.pfos.common.error.CommonErrorCode;
import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.boot.webmvc.error.ErrorController;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class PfosErrorController implements ErrorController {

    private final ErrorResponseFactory factory;

    public PfosErrorController(ErrorResponseFactory factory) {
        this.factory = factory;
    }

    @RawResponse
    @RequestMapping("${server.error.path:${error.path:/error}}")
    public ResponseEntity<ApiResponse<Void>> handleError(HttpServletRequest request) {
        Object statusAttr = request.getAttribute(RequestDispatcher.ERROR_STATUS_CODE);
        int status = statusAttr instanceof Integer i ? i : 500;
        CommonErrorCode code = switch (status) {
            case 401 -> CommonErrorCode.AUTH_TOKEN_INVALID;
            case 403 -> CommonErrorCode.ACCESS_DENIED;
            case 404 -> CommonErrorCode.RESOURCE_NOT_FOUND;
            case 405 -> CommonErrorCode.METHOD_NOT_ALLOWED;
            case 406 -> CommonErrorCode.NOT_ACCEPTABLE;
            case 413 -> CommonErrorCode.PAYLOAD_TOO_LARGE;
            case 415 -> CommonErrorCode.MEDIA_TYPE_NOT_SUPPORTED;
            default -> status >= 400 && status < 500
                    ? CommonErrorCode.REQUEST_MALFORMED
                    : CommonErrorCode.INTERNAL_SERVER_ERROR;
        };
        return factory.responseEntity(code);
    }
}

package com.pfos.common.web;

import com.pfos.common.api.ApiError;
import com.pfos.common.api.ApiResponse;
import com.pfos.common.api.FieldErrorDetail;
import com.pfos.common.error.ErrorCode;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import tools.jackson.databind.ObjectMapper;

public class ErrorResponseFactory {

    private final ApiResponses apiResponses;
    private final ObjectMapper objectMapper;

    public ErrorResponseFactory(ApiResponses apiResponses, ObjectMapper objectMapper) {
        this.apiResponses = apiResponses;
        this.objectMapper = objectMapper;
    }

    public ApiResponse<Void> envelope(ErrorCode code, String message, List<FieldErrorDetail> details) {
        String safeMessage = (message == null || message.isBlank()) ? code.defaultMessage() : message;
        ApiError error = new ApiError(code.code(), code.category(), safeMessage, code.retryable(), details);
        return ApiResponse.error(error, apiResponses.buildMeta(null));
    }

    public ResponseEntity<ApiResponse<Void>> responseEntity(ErrorCode code, String message, List<FieldErrorDetail> details) {
        return ResponseEntity.status(code.httpStatus())
                .contentType(MediaType.APPLICATION_JSON)
                .body(envelope(code, message, details));
    }

    public ResponseEntity<ApiResponse<Void>> responseEntity(ErrorCode code) {
        return responseEntity(code, code.defaultMessage(), List.of());
    }

    public void writeJson(HttpServletResponse response, ErrorCode code) throws IOException {
        response.setStatus(code.httpStatus());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        objectMapper.writeValue(response.getWriter(), envelope(code, code.defaultMessage(), List.of()));
    }
}

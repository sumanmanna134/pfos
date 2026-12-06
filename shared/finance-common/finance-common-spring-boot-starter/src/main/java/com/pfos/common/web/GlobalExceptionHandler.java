package com.pfos.common.web;

import com.pfos.common.api.ApiResponse;
import com.pfos.common.api.FieldErrorDetail;
import com.pfos.common.context.RequestContextHolder;
import com.pfos.common.error.ApplicationException;
import com.pfos.common.error.CommonErrorCode;
import com.pfos.common.idempotency.IdempotentReplayException;
import com.pfos.common.money.InvalidMoneyException;
import jakarta.validation.ConstraintViolationException;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.jdbc.CannotGetJdbcConnectionException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.HttpMediaTypeNotAcceptableException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;
import org.springframework.web.servlet.resource.NoResourceFoundException;

@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    private final ErrorResponseFactory factory;

    public GlobalExceptionHandler(ErrorResponseFactory factory) {
        this.factory = factory;
    }

    @ExceptionHandler(IdempotentReplayException.class)
    public ResponseEntity<String> handleIdempotentReplay(IdempotentReplayException ex) {
        ResponseEntity.BodyBuilder builder = ResponseEntity.status(ex.status())
                .contentType(MediaType.APPLICATION_JSON)
                .header("Idempotent-Replayed", "true");
        if (ex.location() != null && !ex.location().isBlank()) {
            builder.header(HttpHeaders.LOCATION, ex.location());
        }
        return builder.body(ex.responseBodyJson());
    }

    @ExceptionHandler(ApplicationException.class)
    public ResponseEntity<ApiResponse<Void>> handleApplicationException(ApplicationException ex) {
        return factory.responseEntity(ex.errorCode(), ex.getMessage(), ex.details());
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ApiResponse<Void>> handleConstraintViolation(ConstraintViolationException ex) {
        List<FieldErrorDetail> details = ex.getConstraintViolations().stream()
                .map(v -> new FieldErrorDetail(v.getPropertyPath().toString(), "CONSTRAINT_VIOLATION", v.getMessage()))
                .toList();
        return factory.responseEntity(CommonErrorCode.VALIDATION_FAILED, CommonErrorCode.VALIDATION_FAILED.defaultMessage(), details);
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ApiResponse<Void>> handleTypeMismatch(MethodArgumentTypeMismatchException ex) {
        List<FieldErrorDetail> details = List.of(
                new FieldErrorDetail(ex.getName(), "TYPE_MISMATCH", "Invalid parameter value"));
        return factory.responseEntity(CommonErrorCode.VALIDATION_FAILED, CommonErrorCode.VALIDATION_FAILED.defaultMessage(), details);
    }

    @ExceptionHandler(OptimisticLockingFailureException.class)
    public ResponseEntity<ApiResponse<Void>> handleOptimisticLock(OptimisticLockingFailureException ex) {
        return factory.responseEntity(CommonErrorCode.VERSION_CONFLICT);
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ApiResponse<Void>> handleAccessDenied(AccessDeniedException ex) {
        return factory.responseEntity(CommonErrorCode.ACCESS_DENIED);
    }

    @ExceptionHandler({CannotGetJdbcConnectionException.class, DataAccessResourceFailureException.class})
    public ResponseEntity<ApiResponse<Void>> handleDbUnavailable(Exception ex) {
        log.error("Database unavailable (requestId={})", currentRequestId(), ex);
        return factory.responseEntity(CommonErrorCode.DATABASE_UNAVAILABLE);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiResponse<Void>> handleUnexpected(Exception ex) {
        log.error("Unhandled exception (requestId={})", currentRequestId(), ex);
        return factory.responseEntity(CommonErrorCode.INTERNAL_SERVER_ERROR);
    }

    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(
            MethodArgumentNotValidException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        List<FieldErrorDetail> details = ex.getBindingResult().getFieldErrors().stream()
                .map(fe -> new FieldErrorDetail(fe.getField(), toUpperSnake(fe.getCode()), fe.getDefaultMessage()))
                .toList();
        return asObject(factory.responseEntity(CommonErrorCode.VALIDATION_FAILED, CommonErrorCode.VALIDATION_FAILED.defaultMessage(), details));
    }

    @Override
    protected ResponseEntity<Object> handleHandlerMethodValidationException(
            HandlerMethodValidationException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        List<FieldErrorDetail> details = ex.getParameterValidationResults().stream()
                .flatMap(r -> r.getResolvableErrors().stream()
                        .map(err -> new FieldErrorDetail(r.getMethodParameter().getParameterName(), "VALIDATION_ERROR", err.getDefaultMessage())))
                .toList();
        return asObject(factory.responseEntity(CommonErrorCode.VALIDATION_FAILED, CommonErrorCode.VALIDATION_FAILED.defaultMessage(), details));
    }

    @Override
    protected ResponseEntity<Object> handleMissingServletRequestParameter(
            MissingServletRequestParameterException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        List<FieldErrorDetail> details = List.of(
                new FieldErrorDetail(ex.getParameterName(), "MISSING_PARAMETER", ex.getMessage()));
        return asObject(factory.responseEntity(CommonErrorCode.VALIDATION_FAILED, CommonErrorCode.VALIDATION_FAILED.defaultMessage(), details));
    }

    @Override
    protected ResponseEntity<Object> handleHttpMessageNotReadable(
            HttpMessageNotReadableException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        Throwable cursor = ex.getCause();
        while (cursor != null) {
            if (cursor instanceof InvalidMoneyException moneyEx) {
                return asObject(factory.responseEntity(moneyEx.errorCode(), moneyEx.getMessage(), moneyEx.details()));
            }
            cursor = cursor.getCause();
        }
        return asObject(factory.responseEntity(CommonErrorCode.REQUEST_MALFORMED));
    }

    @Override
    protected ResponseEntity<Object> handleHttpRequestMethodNotSupported(
            HttpRequestMethodNotSupportedException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        return asObject(factory.responseEntity(CommonErrorCode.METHOD_NOT_ALLOWED));
    }

    @Override
    protected ResponseEntity<Object> handleHttpMediaTypeNotAcceptable(
            HttpMediaTypeNotAcceptableException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        return asObject(factory.responseEntity(CommonErrorCode.NOT_ACCEPTABLE));
    }

    @Override
    protected ResponseEntity<Object> handleHttpMediaTypeNotSupported(
            HttpMediaTypeNotSupportedException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        return asObject(factory.responseEntity(CommonErrorCode.MEDIA_TYPE_NOT_SUPPORTED));
    }

    @Override
    protected ResponseEntity<Object> handleMaxUploadSizeExceededException(
            MaxUploadSizeExceededException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        return asObject(factory.responseEntity(CommonErrorCode.PAYLOAD_TOO_LARGE));
    }

    @Override
    protected ResponseEntity<Object> handleNoResourceFoundException(
            NoResourceFoundException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        return asObject(factory.responseEntity(CommonErrorCode.RESOURCE_NOT_FOUND));
    }

    @SuppressWarnings("unchecked")
    private static ResponseEntity<Object> asObject(ResponseEntity<ApiResponse<Void>> response) {
        return (ResponseEntity<Object>) (ResponseEntity<?>) response;
    }

    private static String toUpperSnake(String code) {
        if (code == null || code.isBlank()) {
            return "VALIDATION_ERROR";
        }
        StringBuilder sb = new StringBuilder(code.length() + 4);
        for (int i = 0; i < code.length(); i++) {
            char ch = code.charAt(i);
            if (Character.isUpperCase(ch) && i > 0 && Character.isLowerCase(code.charAt(i - 1))) {
                sb.append('_');
            } else if (!Character.isLetterOrDigit(ch)) {
                sb.append('_');
                continue;
            }
            sb.append(Character.toUpperCase(ch));
        }
        return sb.toString();
    }

    private static String currentRequestId() {
        return RequestContextHolder.get().map(ctx -> ctx.requestId()).orElse("none");
    }
}

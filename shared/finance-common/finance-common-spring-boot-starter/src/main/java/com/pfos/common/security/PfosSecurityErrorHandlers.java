package com.pfos.common.security;

import com.pfos.common.error.CommonErrorCode;
import com.pfos.common.web.ErrorResponseFactory;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.jwt.JwtValidationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;

public class PfosSecurityErrorHandlers implements AuthenticationEntryPoint, AccessDeniedHandler {

    private final ErrorResponseFactory factory;

    public PfosSecurityErrorHandlers(ErrorResponseFactory factory) {
        this.factory = factory;
    }

    @Override
    public void commence(
            HttpServletRequest request,
            HttpServletResponse response,
            AuthenticationException authException) throws IOException {
        CommonErrorCode code = isExpired(authException)
                ? CommonErrorCode.AUTH_TOKEN_EXPIRED
                : CommonErrorCode.AUTH_TOKEN_INVALID;
        factory.writeJson(response, code);
    }

    @Override
    public void handle(
            HttpServletRequest request,
            HttpServletResponse response,
            AccessDeniedException accessDeniedException) throws IOException {
        factory.writeJson(response, CommonErrorCode.ACCESS_DENIED);
    }

    private static boolean isExpired(Throwable ex) {
        Throwable cursor = ex;
        while (cursor != null) {
            if (cursor instanceof JwtValidationException jve) {
                boolean expired = jve.getErrors().stream()
                        .anyMatch(err -> err.getDescription() != null
                                && err.getDescription().toLowerCase().contains("expired"));
                if (expired) {
                    return true;
                }
            }
            if (cursor.getMessage() != null && cursor.getMessage().toLowerCase().contains("expired")) {
                return true;
            }
            cursor = cursor.getCause();
        }
        return false;
    }
}

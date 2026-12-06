package com.pfos.common.web;

import com.pfos.common.context.RequestContext;
import com.pfos.common.context.RequestContextHolder;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.web.filter.OncePerRequestFilter;

@Order(Ordered.HIGHEST_PRECEDENCE)
public class RequestContextFilter extends OncePerRequestFilter {

    public static final String HEADER_REQUEST_ID = "X-Request-Id";
    public static final String HEADER_CORRELATION_ID = "X-Correlation-Id";
    public static final String MDC_REQUEST_ID = "requestId";
    public static final String MDC_CORRELATION_ID = "correlationId";

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {

        String incomingReqId = request.getHeader(HEADER_REQUEST_ID);
        String requestId = RequestContext.isValidRequestId(incomingReqId)
                ? incomingReqId
                : RequestContext.newRequestId();

        String incomingCorrId = request.getHeader(HEADER_CORRELATION_ID);
        String correlationId = RequestContext.isValidCorrelationId(incomingCorrId)
                ? incomingCorrId
                : RequestContext.newCorrelationId();

        RequestContext context = new RequestContext(requestId, correlationId);
        RequestContextHolder.set(context);
        MDC.put(MDC_REQUEST_ID, requestId);
        MDC.put(MDC_CORRELATION_ID, correlationId);

        response.setHeader(HEADER_REQUEST_ID, requestId);
        response.setHeader(HEADER_CORRELATION_ID, correlationId);
        if (request.getRequestURI().startsWith("/v1/") || request.getRequestURI().startsWith("/api/v1/")) {
            response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        }

        try {
            filterChain.doFilter(request, response);
        } finally {
            MDC.remove(MDC_REQUEST_ID);
            MDC.remove(MDC_CORRELATION_ID);
            RequestContextHolder.clear();
        }
    }
}

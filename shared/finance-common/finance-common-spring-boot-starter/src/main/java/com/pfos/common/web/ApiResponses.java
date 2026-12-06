package com.pfos.common.web;

import com.pfos.common.api.ApiMeta;
import com.pfos.common.api.ApiResponse;
import com.pfos.common.api.PageMeta;
import com.pfos.common.autoconfigure.PfosCommonProperties;
import com.pfos.common.context.RequestContext;
import com.pfos.common.context.RequestContextHolder;
import com.pfos.common.time.ClockProvider;
import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.http.ResponseEntity;
import org.springframework.web.context.request.ServletRequestAttributes;

public final class ApiResponses {

    private static final Pattern VERSION_PREFIX = Pattern.compile("^/(v\\d+)(?:/|$)");

    private final ClockProvider clockProvider;
    private final PfosCommonProperties properties;

    public ApiResponses(ClockProvider clockProvider, PfosCommonProperties properties) {
        this.clockProvider = clockProvider;
        this.properties = properties;
    }

    public <T> ApiResponse<T> ok(T data) {
        return ApiResponse.ok(data, buildMeta(null));
    }

    public <T> ResponseEntity<ApiResponse<T>> created(T data, URI location) {
        return ResponseEntity.created(location).body(ApiResponse.ok(data, buildMeta(null)));
    }

    public <T> ApiResponse<List<T>> page(List<T> items, PageMeta pageMeta) {
        return ApiResponse.ok(items, buildMeta(pageMeta));
    }

    public ApiMeta buildMeta(PageMeta pageMeta) {
        RequestContext ctx = RequestContextHolder.get()
                .orElseGet(() -> new RequestContext(
                        RequestContext.newRequestId(),
                        RequestContext.newCorrelationId()));
        return new ApiMeta(
                ctx.requestId(),
                ctx.correlationId(),
                clockProvider.now(),
                resolveVersion(),
                pageMeta);
    }

    private String resolveVersion() {
        if (org.springframework.web.context.request.RequestContextHolder.getRequestAttributes()
                instanceof ServletRequestAttributes attrs) {
            HttpServletRequest req = attrs.getRequest();
            Matcher m = VERSION_PREFIX.matcher(req.getRequestURI());
            if (m.find()) {
                return m.group(1);
            }
        }
        return properties.getApi().getDefaultVersion();
    }
}

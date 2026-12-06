package com.pfos.common.idempotency;

import com.pfos.common.autoconfigure.PfosCommonProperties;
import com.pfos.common.error.ApplicationException;
import com.pfos.common.error.CommonErrorCode;
import com.pfos.common.id.OwnerId;
import com.pfos.common.time.ClockProvider;
import com.pfos.common.web.ErrorResponseFactory;
import jakarta.servlet.http.HttpServletRequest;
import java.lang.annotation.Annotation;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.reflect.MethodSignature;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.core.annotation.Order;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import tools.jackson.databind.MapperFeature;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.json.JsonMapper;

@Aspect
@Order(Ordered.HIGHEST_PRECEDENCE)
public class IdempotencyAspect {

    public static final String HEADER_IDEMPOTENCY_KEY = "Idempotency-Key";

    private final JdbcIdempotencyStore store;
    private final TransactionTemplate txTemplate;
    private final TransactionTemplate requiresNewTxTemplate;
    private final ObjectMapper objectMapper;
    private final JsonMapper canonicalMapper;
    private final ErrorResponseFactory errorFactory;
    private final ClockProvider clockProvider;
    private final PfosCommonProperties properties;

    public IdempotencyAspect(
            JdbcIdempotencyStore store,
            TransactionTemplate txTemplate,
            ObjectMapper objectMapper,
            ErrorResponseFactory errorFactory,
            ClockProvider clockProvider,
            PfosCommonProperties properties) {
        this.store = store;
        this.txTemplate = txTemplate;
        this.requiresNewTxTemplate = new TransactionTemplate(
                txTemplate.getTransactionManager(), txTemplate);
        this.requiresNewTxTemplate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.objectMapper = objectMapper;
        this.canonicalMapper = JsonMapper.builder()
                .enable(MapperFeature.SORT_PROPERTIES_ALPHABETICALLY)
                .enable(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS)
                .build();
        this.errorFactory = errorFactory;
        this.clockProvider = clockProvider;
        this.properties = properties;
    }

    @Around("@annotation(com.pfos.common.idempotency.Idempotent)")
    public Object around(ProceedingJoinPoint pjp) throws Throwable {
        HttpServletRequest request = currentRequest();
        IdempotencyKey key = IdempotencyKey.of(request.getHeader(HEADER_IDEMPOTENCY_KEY));
        String ownerId = resolveOwnerId();
        String canonicalBody = canonicalizeRequestBody(pjp);
        String fingerprint = RequestFingerprint.sign(
                request.getMethod(), request.getRequestURI(), request.getQueryString(), canonicalBody);
        Instant expiresAt = clockProvider.now().plus(properties.getIdempotency().getRetentionDays(), ChronoUnit.DAYS);

        Outcome outcome = txTemplate.execute(status -> executeInsideTx(pjp, status, ownerId, key.value(), fingerprint, expiresAt));
        if (outcome == null) {
            throw new ApplicationException(CommonErrorCode.INTERNAL_SERVER_ERROR);
        }
        return switch (outcome) {
            case Outcome.Success s -> s.value();
            case Outcome.ClientErrorRollback c -> {
                requiresNewTxTemplate.executeWithoutResult(status -> {
                    if (store.tryClaim(ownerId, key.value(), fingerprint, expiresAt)) {
                        store.complete(ownerId, key.value(), c.httpStatus(), c.responseBodyJson(), null);
                    }
                });
                throw c.exception();
            }
            case Outcome.Failure f -> throw f.throwable();
        };
    }

    private Outcome executeInsideTx(
            ProceedingJoinPoint pjp,
            TransactionStatus txStatus,
            String ownerId,
            String idemKey,
            String fingerprint,
            Instant expiresAt) {
        try {
            store.setLocalLockTimeout(properties.getIdempotency().getLockTimeout());
            boolean claimed = store.tryClaim(ownerId, idemKey, fingerprint, expiresAt);
            if (!claimed) {
                JdbcIdempotencyStore.StoredRecord existing = store.find(ownerId, idemKey)
                        .orElseThrow(() -> new ApplicationException(CommonErrorCode.REQUEST_IN_PROGRESS));
                if (!fingerprint.equals(existing.fingerprint())) {
                    return new Outcome.Failure(new ApplicationException(CommonErrorCode.IDEMPOTENCY_KEY_REUSED));
                }
                return new Outcome.Failure(new IdempotentReplayException(
                        existing.responseStatus(), existing.responseBodyJson(), existing.location()));
            }
        } catch (DataAccessException ex) {
            if (JdbcIdempotencyStore.isLockTimeout(ex)) {
                txStatus.setRollbackOnly();
                return new Outcome.Failure(new ApplicationException(CommonErrorCode.REQUEST_IN_PROGRESS));
            }
            throw ex;
        }

        Object savepoint = txStatus.createSavepoint();
        try {
            Object result = pjp.proceed();
            int httpStatus = resolveDefaultStatus(pjp);
            Object body = result;
            String location = null;
            if (result instanceof ResponseEntity<?> entity) {
                httpStatus = entity.getStatusCode().value();
                body = entity.getBody();
                location = entity.getHeaders().getFirst(HttpHeaders.LOCATION);
            }
            String json = objectMapper.writeValueAsString(body);
            store.complete(ownerId, idemKey, httpStatus, json, location);
            txStatus.releaseSavepoint(savepoint);
            return new Outcome.Success(result);
        } catch (ApplicationException ex) {
            int codeStatus = ex.errorCode().httpStatus();
            if (codeStatus >= 400 && codeStatus < 500) {
                txStatus.rollbackToSavepoint(savepoint);
                Object errorEnvelope = errorFactory.envelope(ex.errorCode(), ex.getMessage(), ex.details());
                String json = objectMapper.writeValueAsString(errorEnvelope);
                if (txStatus.isRollbackOnly()) {
                    txStatus.setRollbackOnly();
                    return new Outcome.ClientErrorRollback(ex, codeStatus, json);
                }
                store.complete(ownerId, idemKey, codeStatus, json, null);
                return new Outcome.Failure(ex);
            }
            txStatus.setRollbackOnly();
            return new Outcome.Failure(ex);
        } catch (Throwable t) {
            txStatus.setRollbackOnly();
            return new Outcome.Failure(t);
        }
    }

    private static int resolveDefaultStatus(ProceedingJoinPoint pjp) {
        if (pjp.getSignature() instanceof MethodSignature sig) {
            ResponseStatus ann = AnnotatedElementUtils.findMergedAnnotation(sig.getMethod(), ResponseStatus.class);
            if (ann != null) {
                return ann.code().value();
            }
        }
        return 200;
    }

    private String canonicalizeRequestBody(ProceedingJoinPoint pjp) {
        if (!(pjp.getSignature() instanceof MethodSignature sig)) {
            return "";
        }
        Annotation[][] paramAnns = sig.getMethod().getParameterAnnotations();
        Object[] args = pjp.getArgs();
        for (int i = 0; i < paramAnns.length; i++) {
            for (Annotation ann : paramAnns[i]) {
                if (ann instanceof RequestBody && args[i] != null) {
                    return canonicalMapper.writeValueAsString(args[i]);
                }
            }
        }
        return "";
    }

    private static HttpServletRequest currentRequest() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs) {
            return attrs.getRequest();
        }
        throw new IllegalStateException("Idempotent method invoked outside servlet request");
    }

    private static String resolveOwnerId() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof Jwt jwt && jwt.getSubject() != null) {
            return jwt.getSubject();
        }
        return OwnerId.ANONYMOUS.value();
    }

    private sealed interface Outcome permits Outcome.Success, Outcome.ClientErrorRollback, Outcome.Failure {
        record Success(Object value) implements Outcome {}
        record ClientErrorRollback(ApplicationException exception, int httpStatus, String responseBodyJson) implements Outcome {}
        record Failure(Throwable throwable) implements Outcome {}
    }
}

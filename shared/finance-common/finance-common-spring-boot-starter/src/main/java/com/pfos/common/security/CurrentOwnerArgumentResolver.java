package com.pfos.common.security;

import com.pfos.common.error.ApplicationException;
import com.pfos.common.error.CommonErrorCode;
import com.pfos.common.id.OwnerId;
import org.springframework.core.MethodParameter;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;

public class CurrentOwnerArgumentResolver implements HandlerMethodArgumentResolver {

    @Override
    public boolean supportsParameter(MethodParameter parameter) {
        return parameter.hasParameterAnnotation(CurrentOwner.class)
                && OwnerId.class.isAssignableFrom(parameter.getParameterType());
    }

    @Override
    public Object resolveArgument(
            MethodParameter parameter,
            ModelAndViewContainer mavContainer,
            NativeWebRequest webRequest,
            WebDataBinderFactory binderFactory) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof Jwt jwt) {
            String sub = jwt.getSubject();
            if (sub != null && !sub.isBlank()) {
                try {
                    return OwnerId.of(sub);
                } catch (IllegalArgumentException ex) {
                    throw new ApplicationException(CommonErrorCode.AUTH_TOKEN_INVALID);
                }
            }
        }
        CurrentOwner annotation = parameter.getParameterAnnotation(CurrentOwner.class);
        if (annotation == null || annotation.required()) {
            throw new ApplicationException(CommonErrorCode.AUTH_TOKEN_INVALID);
        }
        return OwnerId.ANONYMOUS;
    }
}

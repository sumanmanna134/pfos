package com.pfos.common.masking;

import jdk.jshell.Snippet;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

@Target({ElementType.FIELD, ElementType.RECORD_COMPONENT, ElementType.PARAMETER})
@Retention(RetentionPolicy.RUNTIME)
public @interface Sensitive {
    Kind kind() default Kind.AUTO;

    enum Kind{
        AUTO,
        TOKEN,
        ACCOUNT_NUMBER,
        EMAIL
    }
}

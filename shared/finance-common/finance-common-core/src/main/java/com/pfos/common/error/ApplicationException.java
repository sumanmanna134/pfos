package com.pfos.common.error;

import com.pfos.common.api.FieldErrorDetail;

import java.util.List;
import java.util.Objects;

public class ApplicationException extends RuntimeException{
    private final ErrorCode errorCode;
    private final List<FieldErrorDetail> details;

    public ApplicationException(ErrorCode errorCode){
        this(errorCode, errorCode.defaultMessage(), List.of(), null);
    }

    public ApplicationException(ErrorCode errorCode, String message, List<FieldErrorDetail> details){
        this(errorCode, message, details, null);
    }

    public ApplicationException(ErrorCode errorCode, String message){
        this(errorCode, message, List.of(), null);
    }

    public ApplicationException(ErrorCode errorCode,String message, List<FieldErrorDetail> details, Throwable cause) {
        super(message==null || message.isBlank()? errorCode.defaultMessage() : message, cause);
        this.errorCode = Objects.requireNonNull(errorCode, "errorCode");
        this.details = details==null? List.of(): List.copyOf(details);
    }

    public ErrorCode errorCode(){
        return errorCode;
    }
    public List<FieldErrorDetail> details(){
        return  details;
    }


}

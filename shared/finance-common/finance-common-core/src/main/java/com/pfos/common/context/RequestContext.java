package com.pfos.common.context;

import com.github.f4b6a3.ulid.Ulid;
import com.pfos.common.id.PrefixedUlid;

import java.util.UUID;

public record RequestContext (String requestId, String correlationId){
    public RequestContext{
        if(!isValidRequestId(requestId)){
            throw new IllegalArgumentException("Invalid requestId");
        }

        if(!isValidCorrelationId(correlationId)){
            throw new IllegalArgumentException("Invalid correlationId");
        }

    }


    public static String newRequestId(){
        return PrefixedUlid.generate("req");
    }

    public static String newCorrelationId(){
        return PrefixedUlid.generate("cor").substring(4);
    }

    public static boolean isValidRequestId(String value){
        return PrefixedUlid.isValid("req", value);
    }

    public static boolean isValidCorrelationId(String value){
        if(value==null || value.isBlank()){
            return false;
        }
        if(PrefixedUlid.CROCKFORD_UPPER_26.matcher(value).matches() && Ulid.isValid(value)){
            return true;
        }

        try{
            UUID.fromString(value);
            return value.length()==36;
        }catch (IllegalArgumentException ex){
            return false;
        }
    }
}

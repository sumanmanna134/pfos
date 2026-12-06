package com.pfos.common.idempotency;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Objects;

public final class RequestFingerprint {
    private RequestFingerprint(){

    }

    public static String sign(String method, String path, String requestBody){
        Objects.requireNonNull(method, "method");
        Objects.requireNonNull(path, "path");
        String body = requestBody==null ? "": requestBody;
        try{
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest((method+"\n"+path+"\n"+body).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        }catch (NoSuchAlgorithmException ex){
            throw new IllegalStateException("Something went wrong!, algorithm unavailable", ex);
        }
    }
}

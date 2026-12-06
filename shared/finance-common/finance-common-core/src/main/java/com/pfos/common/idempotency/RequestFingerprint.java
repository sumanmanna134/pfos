package com.pfos.common.idempotency;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.Objects;
import java.util.stream.Collectors;

public final class RequestFingerprint {
    private RequestFingerprint(){

    }

    public static String sign(String method, String path, String requestBody){
        return sign(method, path, null, requestBody);
    }

    public static String sign(String method, String path, String queryString, String requestBody){
        Objects.requireNonNull(method, "method");
        Objects.requireNonNull(path, "path");
        String body = requestBody==null ? "": requestBody;
        String sortedQuery = canonicalQuery(queryString);
        String target = sortedQuery.isEmpty() ? path : path + "?" + sortedQuery;
        try{
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest((method+"\n"+target+"\n"+body).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        }catch (NoSuchAlgorithmException ex){
            throw new IllegalStateException("Something went wrong!, algorithm unavailable", ex);
        }
    }

    private static String canonicalQuery(String queryString) {
        if (queryString == null || queryString.isBlank()) {
            return "";
        }
        return Arrays.stream(queryString.split("&"))
                .filter(part -> !part.isEmpty())
                .sorted()
                .collect(Collectors.joining("&"));
    }
}

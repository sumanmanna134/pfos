package com.pfos.common.id;

import com.github.f4b6a3.ulid.Ulid;
import com.github.f4b6a3.ulid.UlidCreator;

import java.util.regex.Pattern;

public final class PrefixedUlid {
    private static final Pattern PREFIX_PATTERN = Pattern.compile("^[a-z]{2,4}$");
    // Excludes I,L,O U to avoid visual confusion
    public static final Pattern CROCKFORD_UPPER_26 = Pattern.compile("^[0-9A-HJKMNP-TV-Z]{26}$");

    private PrefixedUlid(){}

    public static String generate(String prefix){
        validatePrefix(prefix);
        return prefix+"_"+ UlidCreator.getMonotonicUlid().toString();
    }

    public static String parse(String expectedPrefix, String value){
        validatePrefix(expectedPrefix);
        if(!isValid(expectedPrefix, value)){
            throw new IllegalArgumentException("Invalid prefixed ULID for prefix '"+ expectedPrefix + "'");
        }
        return value;

    }

    public static boolean isValid(String expectedPrefix, String value){
        if(!isValidPrefix(expectedPrefix) || value == null){
            return false;
        }
        int sep = value.indexOf("_");
        if(sep<=0 || !value.substring(0,sep).equals(expectedPrefix)){
            return false;
        }

        String body = value.substring(sep+1);
        return CROCKFORD_UPPER_26.matcher(body).matches() && Ulid.isValid(body);
    }

    private static void validatePrefix(String prefix){
        if(!isValidPrefix(prefix)){
            throw new IllegalArgumentException("prefix must be 2-4 lowercase ASCII letters");
        }
    }

    private static boolean isValidPrefix(String prefix){
        return prefix != null && PREFIX_PATTERN.matcher(prefix).matches();
    }
}

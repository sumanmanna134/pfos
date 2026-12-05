package com.pfos.common.masking;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class SensitiveDataMaker {
    private static Pattern BEARER_PATTERN = Pattern.compile("(?i)(Bearer\\s+)[A-Za-z0-9._~+/=-]+");
    private static final Pattern JWT_PATTERN = Pattern.compile("\\beyJ[A-Za-z0-9_-]{4,}\\.[A-Za-z0-9_-]{4,}\\.[A-Za-z0-9_-]{4,}\\b");
    private static final Pattern DIGIT_RUN_PATTERN = Pattern.compile("(?<!\\d)(\\d{9,18})(?!\\d)");
    private static final Pattern EMAIL_PATTERN = Pattern.compile("([A-Za-z0-9._%+-]+)@([A-Za-z0-9.-]+\\.[A-Za-z]{2,})");

    public String mask(String value, Sensitive.Kind sensitiveKind) {
        if(value == null|| value.isBlank()){
            return value;

        }

        return switch (sensitiveKind){
            case AUTO -> maskAuto(value);
            case TOKEN -> "***";
            case ACCOUNT_NUMBER -> maskAccount(value);

            case EMAIL -> maskEmail(value);
        };
    }

    private static String maskAuto(String value){
        if(value.contains("@")){
            return maskEmail(value);
        }
        String digitsOnly = value.replaceAll("\\s+","");
        if(digitsOnly.matches("\\d{6,18}")){
            return maskAccount(value);
        }
        return "****";
    }

    private String maskText(String text){
        if(text==null || text.isEmpty()){
            return  text;
        }
        String out = BEARER_PATTERN.matcher(text).replaceAll("$1***");
        out = JWT_PATTERN.matcher(out).replaceAll("***");
        out = EMAIL_PATTERN.matcher(out).replaceAll(m-> maskLocalPart(m.group(1))+"@"+m.group(2));
        Matcher digits = DIGIT_RUN_PATTERN.matcher(out);
        StringBuilder sb = new StringBuilder();
        while (digits.find()) {
            digits.appendReplacement(sb, Matcher.quoteReplacement(maskAccount(digits.group(1))));

        }
        digits.appendTail(sb);
        return sb.toString();
    }


    private static String maskAccount(String raw){
        String trimmed = raw.trim();
        if(trimmed.length() <=4){
            return "XXXX";
        }
        return "XXXX"+trimmed.substring(trimmed.length()-4);
    }

    private static String maskEmail(String email){
        int at = email.indexOf("@");
        if(at<=0 || at == email.length()-1){
            return "***";
        }
        return maskLocalPart(email.substring(0,at))+email.substring(at);
    }
    private static String maskLocalPart(String local){
        if(local.length()<=1){
            return "***";
        }
        return local.charAt(0)+"***";
    }
}

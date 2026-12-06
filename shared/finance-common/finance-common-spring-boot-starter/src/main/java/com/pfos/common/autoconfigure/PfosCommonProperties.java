package com.pfos.common.autoconfigure;

import java.util.ArrayList;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "pfos")
public class PfosCommonProperties {

    private final Api api = new Api();
    private final Money money = new Money();
    private final Security security = new Security();
    private final Idempotency idempotency = new Idempotency();

    public Api getApi() {
        return api;
    }

    public Money getMoney() {
        return money;
    }

    public Security getSecurity() {
        return security;
    }

    public Idempotency getIdempotency() {
        return idempotency;
    }

    public static class Api {
        private String defaultVersion = "v1";

        public String getDefaultVersion() {
            return defaultVersion;
        }

        public void setDefaultVersion(String defaultVersion) {
            this.defaultVersion = defaultVersion;
        }
    }

    public static class Money {
        private List<String> currencies = new ArrayList<>(List.of("INR"));

        public List<String> getCurrencies() {
            return currencies;
        }

        public void setCurrencies(List<String> currencies) {
            this.currencies = currencies;
        }
    }

    public static class Security {
        private String jwksUri;
        private String issuer = "pfos-identity";
        private List<String> publicPaths = new ArrayList<>();
        private long clockSkewSeconds = 30;

        public String getJwksUri() {
            return jwksUri;
        }

        public void setJwksUri(String jwksUri) {
            this.jwksUri = jwksUri;
        }

        public String getIssuer() {
            return issuer;
        }

        public void setIssuer(String issuer) {
            this.issuer = issuer;
        }

        public List<String> getPublicPaths() {
            return publicPaths;
        }

        public void setPublicPaths(List<String> publicPaths) {
            this.publicPaths = publicPaths;
        }

        public long getClockSkewSeconds() {
            return clockSkewSeconds;
        }

        public void setClockSkewSeconds(long clockSkewSeconds) {
            this.clockSkewSeconds = clockSkewSeconds;
        }
    }

    public static class Idempotency {
        private int retentionDays = 30;
        private int cleanupBatchSize = 1000;
        private String lockTimeout = "5s";
        private boolean cleanupEnabled = true;

        public boolean isCleanupEnabled() {
            return cleanupEnabled;
        }

        public void setCleanupEnabled(boolean cleanupEnabled) {
            this.cleanupEnabled = cleanupEnabled;
        }

        public int getRetentionDays() {
            return retentionDays;
        }

        public void setRetentionDays(int retentionDays) {
            this.retentionDays = retentionDays;
        }

        public int getCleanupBatchSize() {
            return cleanupBatchSize;
        }

        public void setCleanupBatchSize(int cleanupBatchSize) {
            this.cleanupBatchSize = cleanupBatchSize;
        }

        public String getLockTimeout() {
            return lockTimeout;
        }

        public void setLockTimeout(String lockTimeout) {
            this.lockTimeout = lockTimeout;
        }
    }
}

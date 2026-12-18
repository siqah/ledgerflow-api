package com.ledgerflow.api.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;

@ConfigurationProperties(prefix = "app")
public class AppProperties {

    private final Cors cors = new Cors();
    private final RateLimit rateLimit = new RateLimit();
    private final Pagination pagination = new Pagination();
    private final Wallet wallet = new Wallet();

    public Cors getCors() {
        return cors;
    }

    public RateLimit getRateLimit() {
        return rateLimit;
    }

    public Pagination getPagination() {
        return pagination;
    }

    public Wallet getWallet() {
        return wallet;
    }

    public static class Cors {
        private String allowedOrigins = "http://localhost:5173,http://127.0.0.1:5173,http://localhost:4173";

        public String getAllowedOrigins() {
            return allowedOrigins;
        }

        public void setAllowedOrigins(String allowedOrigins) {
            this.allowedOrigins = allowedOrigins;
        }

        public List<String> originList() {
            return Arrays.stream(allowedOrigins.split(","))
                    .map(String::trim)
                    .filter(origin -> !origin.isEmpty())
                    .toList();
        }
    }

    public static class RateLimit {
        private boolean enabled = true;
        private boolean trustForwardedFor = false;
        private final Limit auth = new Limit(10, 0.5d);
        private final Limit transfers = new Limit(30, 1d);

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        public boolean isTrustForwardedFor() {
            return trustForwardedFor;
        }

        public void setTrustForwardedFor(boolean trustForwardedFor) {
            this.trustForwardedFor = trustForwardedFor;
        }

        public Limit getAuth() {
            return auth;
        }

        public Limit getTransfers() {
            return transfers;
        }
    }

    public static class Limit {
        private int capacity;
        private double refillPerSecond;

        public Limit() {
            this(10, 0.5d);
        }

        public Limit(int capacity, double refillPerSecond) {
            this.capacity = capacity;
            this.refillPerSecond = refillPerSecond;
        }

        public int getCapacity() {
            return capacity;
        }

        public void setCapacity(int capacity) {
            this.capacity = capacity;
        }

        public double getRefillPerSecond() {
            return refillPerSecond;
        }

        public void setRefillPerSecond(double refillPerSecond) {
            this.refillPerSecond = refillPerSecond;
        }
    }

    public static class Pagination {
        private int maxPageSize = 100;

        public int getMaxPageSize() {
            return maxPageSize;
        }

        public void setMaxPageSize(int maxPageSize) {
            this.maxPageSize = maxPageSize;
        }
    }

    public static class Wallet {
        private BigDecimal initialBalance = new BigDecimal("1000.00");
        private BigDecimal treasuryBalance = new BigDecimal("10000000.00");

        public BigDecimal getInitialBalance() {
            return initialBalance;
        }

        public void setInitialBalance(BigDecimal initialBalance) {
            this.initialBalance = initialBalance;
        }

        public BigDecimal getTreasuryBalance() {
            return treasuryBalance;
        }

        public void setTreasuryBalance(BigDecimal treasuryBalance) {
            this.treasuryBalance = treasuryBalance;
        }
    }
}

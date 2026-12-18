package com.ledgerflow.api.config;

import org.springframework.stereotype.Component;

import java.util.concurrent.ConcurrentHashMap;

@Component
public class RateLimiter {

    private final AppProperties appProperties;
    private final ConcurrentHashMap<String, Bucket> buckets = new ConcurrentHashMap<>();

    public RateLimiter(AppProperties appProperties) {
        this.appProperties = appProperties;
    }

    public boolean tryAcquire(String group, String clientKey) {
        if (!appProperties.getRateLimit().isEnabled()) {
            return true;
        }
        AppProperties.Limit limit = limitFor(group);
        if (limit == null || limit.getCapacity() <= 0) {
            return true;
        }
        Bucket bucket = buckets.computeIfAbsent(group + ":" + clientKey,
                ignored -> new Bucket(limit.getCapacity(), limit.getRefillPerSecond()));
        return bucket.tryAcquire();
    }

    public long retryAfterSeconds(String group) {
        AppProperties.Limit limit = limitFor(group);
        if (limit == null || limit.getRefillPerSecond() <= 0d) {
            return 60L;
        }
        return Math.max(1L, (long) Math.ceil(1.0d / limit.getRefillPerSecond()));
    }

    public void reset() {
        buckets.clear();
    }

    private AppProperties.Limit limitFor(String group) {
        return switch (group) {
            case "auth" -> appProperties.getRateLimit().getAuth();
            case "transfers" -> appProperties.getRateLimit().getTransfers();
            default -> null;
        };
    }

    private static final class Bucket {
        private final double capacity;
        private final double refillPerSecond;
        private double tokens;
        private long lastNanos;

        private Bucket(int capacity, double refillPerSecond) {
            this.capacity = capacity;
            this.refillPerSecond = refillPerSecond;
            this.tokens = capacity;
            this.lastNanos = System.nanoTime();
        }

        private synchronized boolean tryAcquire() {
            long now = System.nanoTime();
            double elapsedSeconds = (now - lastNanos) / 1_000_000_000d;
            if (elapsedSeconds > 0d) {
                tokens = Math.min(capacity, tokens + (elapsedSeconds * refillPerSecond));
                lastNanos = now;
            }
            if (tokens < 1d) {
                return false;
            }
            tokens -= 1d;
            return true;
        }
    }
}

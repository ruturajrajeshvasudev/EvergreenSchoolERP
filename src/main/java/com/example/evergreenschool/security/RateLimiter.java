package com.example.evergreenschool.security;

import com.example.evergreenschool.config.RateLimitProperties.Rule;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.github.benmanes.caffeine.cache.Ticker;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Counts per key in the memory of this server. The time starts at the first call
 * and is not extended by refused calls, so nobody waits longer than one window.
 */
public class RateLimiter {

    // Keeps the memory small when calls come from very many addresses
    private static final int MAX_KEYS = 50_000;

    private final int limit;

    private final long windowNanos;

    private final Ticker ticker;

    private final Cache<String, Window> windows;


    public RateLimiter(Rule rule) {
        this(rule, Ticker.systemTicker());
    }


    RateLimiter(Rule rule, Ticker ticker) {

        this.limit = rule.limit();
        this.windowNanos = rule.window().toNanos();
        this.ticker = ticker;
        this.windows = Caffeine.newBuilder()
                .maximumSize(MAX_KEYS)
                .expireAfterWrite(rule.window())
                .ticker(ticker)
                .build();
    }


    public Result tryAcquire(String key) {

        Window window = windows.get(key, k -> new Window(ticker.read()));

        // Check and count in one step, so parallel calls cannot pass together
        int before = window.count.getAndUpdate(
                count -> count < limit ? count + 1 : count);

        if (before < limit) {
            return Result.ALLOWED;
        }

        long nanosLeft = windowNanos - (ticker.read() - window.start);

        return new Result(
                false,
                Math.max(1, TimeUnit.NANOSECONDS.toSeconds(nanosLeft) + 1),
                window.refused.compareAndSet(false, true)
        );
    }


    /** Gives one call back, for a call that should not count. */
    public void release(String key) {

        Window window = windows.getIfPresent(key);

        if (window != null) {
            window.count.updateAndGet(count -> Math.max(0, count - 1));
        }
    }


    public void reset(String key) {
        windows.invalidate(key);
    }


    /**
     * @param firstRefusal true once per window, so that a flood of calls does not
     *                     also flood the log file
     */
    public record Result(boolean allowed, long retryAfterSeconds, boolean firstRefusal) {

        private static final Result ALLOWED = new Result(true, 0, false);
    }


    private static final class Window {

        private final long start;
        private final AtomicInteger count = new AtomicInteger();
        private final AtomicBoolean refused = new AtomicBoolean();

        private Window(long start) {
            this.start = start;
        }
    }
}

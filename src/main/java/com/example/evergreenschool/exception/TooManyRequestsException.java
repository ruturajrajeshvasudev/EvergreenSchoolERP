package com.example.evergreenschool.exception;

import lombok.Getter;

@Getter
public class TooManyRequestsException extends RuntimeException {

    private final long retryAfterSeconds;

    public TooManyRequestsException(String reason, long retryAfterSeconds) {
        super(message(reason, retryAfterSeconds));
        this.retryAfterSeconds = retryAfterSeconds;
    }

    /** For example "Too many requests. Please try again in 40 seconds." */
    public static String message(String reason, long retryAfterSeconds) {

        long minutes = Math.ceilDiv(retryAfterSeconds, 60);

        return reason + " Please try again in "
                + (retryAfterSeconds < 60
                ? retryAfterSeconds + (retryAfterSeconds == 1 ? " second." : " seconds.")
                : minutes + (minutes == 1 ? " minute." : " minutes."));
    }
}

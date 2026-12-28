package com.example.evergreenschool.service;

import jakarta.servlet.http.HttpServletRequest;

public interface CommonExceptionCaptureService {

    /**
     * Saves the exception with the logged-in user and the API. Returns at once,
     * and never throws.
     */
    void capture(Throwable exception, HttpServletRequest request);

    /**
     * The same, for code that is not answering a request, such as a scheduled job.
     *
     * @param source what was running, for example "Fee reminder job"
     */
    void capture(Throwable exception, String source, Long userId);
}

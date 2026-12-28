package com.example.evergreenschool.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;

/**
 * The limits from application.properties. The application does not start when one
 * is missing, so a typing mistake can never switch a limit off.
 */
@Validated
@ConfigurationProperties("app.rate-limit")
public record RateLimitProperties(

        // Every API of a logged-in user
        @NotNull @Valid Rule user,

        // Every call without a valid login, per IP address
        @NotNull @Valid Rule anonymousIp,

        // Every login call, right or wrong password, per IP address
        @NotNull @Valid Rule loginIp,

        // Wrong passwords for one account from one IP address (or one known browser)
        @NotNull @Valid Rule wrongPassword,

        // Wrong passwords for one account from all unknown browsers together
        @NotNull @Valid Rule wrongPasswordAccount,

        // Wrong passwords for any account from one IP address
        @NotNull @Valid Rule wrongPasswordIp

) {

    public record Rule(@Min(1) int limit, @NotNull Duration window) {
    }
}

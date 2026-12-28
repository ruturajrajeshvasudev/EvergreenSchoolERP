package com.example.evergreenschool.security;

import com.example.evergreenschool.config.RateLimitProperties;
import com.example.evergreenschool.config.RateLimitProperties.Rule;
import com.example.evergreenschool.exception.TooManyRequestsException;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

class RateLimitTest {

    private static final Duration MINUTE = Duration.ofMinutes(1);
    private static final Duration QUARTER = Duration.ofMinutes(15);

    static final RateLimitProperties LIMITS = new RateLimitProperties(
            new Rule(100, MINUTE), new Rule(300, MINUTE), new Rule(60, MINUTE),
            new Rule(5, QUARTER), new Rule(50, QUARTER), new Rule(100, QUARTER));

    private static final String SECRET = "c2VjcmV0LXNlY3JldC1zZWNyZXQtc2VjcmV0LXNlY3JldA==";

    private final PasswordAttemptLimiter passwords = new PasswordAttemptLimiter(LIMITS);

    // COUNTING

    @Test
    void refusesOverTheLimitAndAllowsAgainAfterTheWindow() {
        AtomicLong now = new AtomicLong();
        RateLimiter limiter = new RateLimiter(new Rule(2, MINUTE), now::get);

        assertTrue(limiter.tryAcquire("a").allowed());
        assertTrue(limiter.tryAcquire("a").allowed());

        now.set(Duration.ofSeconds(20).toNanos());
        RateLimiter.Result refused = limiter.tryAcquire("a");
        assertFalse(refused.allowed());
        assertTrue(refused.firstRefusal());
        assertEquals(41, refused.retryAfterSeconds());
        assertFalse(limiter.tryAcquire("a").firstRefusal());
        assertTrue(limiter.tryAcquire("b").allowed());

        // The refused calls did not make the wait longer
        now.set(Duration.ofSeconds(61).toNanos());
        assertTrue(limiter.tryAcquire("a").allowed());
    }

    @Test
    void parallelCallsCannotPassTogether() {
        RateLimiter limiter = new RateLimiter(new Rule(5, MINUTE));

        assertEquals(5, IntStream.range(0, 1000).parallel()
                .filter(i -> limiter.tryAcquire("a").allowed()).count());
    }

    @Test
    void oneIpv6CustomerIsOneAddress() {
        assertEquals("203.0.113.9", ClientAddress.key("203.0.113.9"));
        assertEquals(ClientAddress.key("2001:db8:1:2::1"),
                ClientAddress.key("2001:db8:1:2:ffff:1:2:3"));
        assertNotEquals(ClientAddress.key("2001:db8:1:2::1"),
                ClientAddress.key("2001:db8:1:3::1"));
    }

    // WRONG PASSWORDS

    @Test
    void fiveWrongPasswordsFromOneAddressDoNotStopAnotherAddress() {
        wrong(5, "user:1", "1.1.1.1", null);

        TooManyRequestsException refused = assertThrows(TooManyRequestsException.class,
                () -> passwords.startLogin("user:1", "1.1.1.1", null));
        assertEquals("Too many login attempts. Please try again in 15 minutes.",
                refused.getMessage());
        assertTrue(refused.getRetryAfterSeconds() <= 900);

        passwords.startLogin("user:1", "2.2.2.2", null);
        passwords.startLogin("user:2", "1.1.1.1", null);
    }

    @Test
    void correctPasswordForgetsTheEarlierWrongOnes() {
        wrong(4, "user:1", "1.1.1.1", null);
        passwords.startLogin("user:1", "1.1.1.1", null).succeeded();
        wrong(5, "user:1", "1.1.1.1", null);
        assertRefused("user:1", "1.1.1.1", null);
    }

    @Test
    void wholeSchoolCanLogInFromOneAddress() {
        for (int user = 0; user < 500; user++) {
            passwords.startLogin("user:" + user, "1.1.1.1", null).succeeded();
        }
    }

    @Test
    void guessesFromManyAddressesStopButTheOwnersBrowserStillWorks() {
        for (int i = 0; i < 10; i++) {
            wrong(5, "user:1", "10.0.0." + i, null);
        }
        assertRefused("user:1", "3.3.3.3", null);

        passwords.startLogin("user:1", "3.3.3.3", "own-browser").succeeded();
        wrong(5, "user:1", "3.3.3.3", "own-browser");
        assertRefused("user:1", "3.3.3.3", "own-browser");
    }

    @Test
    void oneAddressCannotTryManyAccounts() {
        for (int user = 0; user < 100; user++) {
            wrong(1, "user:" + user, "1.1.1.1", null);
        }
        assertRefused("user:200", "1.1.1.1", null);
    }

    @Test
    void refusedAttemptsAreNotCountedForTheAccount() {
        wrong(5, "user:1", "1.1.1.1", null);
        for (int i = 0; i < 100; i++) {
            assertRefused("user:1", "1.1.1.1", null);
        }
        passwords.startLogin("user:1", "2.2.2.2", null);
    }

    // KNOWN BROWSER COOKIE

    @Test
    void deviceCookieIsOnlyForItsUserAndIsNotALogin() {
        DeviceCookieService cookies = new DeviceCookieService(SECRET, true);
        String cookie = cookies.create(7L).getValue();

        assertNotNull(cookies.findDeviceId(cookie, 7L));
        assertNull(cookies.findDeviceId(cookie, 8L));
        assertNull(cookies.findDeviceId(cookie + "x", 7L));
        assertNull(cookies.findDeviceId(null, 7L));

        JwtService jwtService = new JwtService(SECRET, 900_000);
        assertThrows(Exception.class, () -> jwtService.readAccessToken(cookie));
    }

    // API CALLS

    @Test
    void userOverTheLimitGets429AndANewSessionIsNotAffected() throws Exception {
        ApiRateLimiter limiter = new ApiRateLimiter(LIMITS);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/modules");
        var token = new JwtService.AccessToken(1L, 3L);

        for (int i = 0; i < 100; i++) {
            assertTrue(limiter.allowUser(token, request, new MockHttpServletResponse()));
        }

        MockHttpServletResponse response = new MockHttpServletResponse();
        assertFalse(limiter.allowUser(token, request, response));
        assertEquals(429, response.getStatus());
        assertNotNull(response.getHeader("Retry-After"));
        assertTrue(response.getContentAsString().startsWith("{\"message\":\"Too many requests."));

        assertTrue(limiter.allowUser(new JwtService.AccessToken(1L, 4L),
                request, new MockHttpServletResponse()));
    }

    private void wrong(int times, String account, String ip, String deviceId) {
        for (int i = 0; i < times; i++) {
            passwords.startLogin(account, ip, deviceId);
        }
    }

    private void assertRefused(String account, String ip, String deviceId) {
        assertThrows(TooManyRequestsException.class,
                () -> passwords.startLogin(account, ip, deviceId));
    }
}

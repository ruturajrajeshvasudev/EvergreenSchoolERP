package com.example.evergreenschool.api;

import com.example.evergreenschool.api.support.*;
import org.junit.jupiter.api.*;

import static org.assertj.core.api.Assertions.assertThat;

/** The limits themselves, small here. All other tests run without them. */
@org.springframework.test.context.TestPropertySource(properties = {
        "app.rate-limit.user.limit=15",
        "app.rate-limit.wrong-password.limit=3"
})
class RateLimitApiTest extends ApiTest {

    @BeforeAll
    @AfterAll
    void noTokenOfAnotherContext() {
        forgetRootToken();
    }

    @Test
    void tooManyCallsAndTooManyWrongPasswords() {
        // Through SQL, because the limit is too small to make a school with the API
        String username = "limited" + next();
        db.update("INSERT INTO users (first_name, last_name, username, password_hash, status, "
                + "created_at, updated_at) SELECT 'A', 'B', ?, password_hash, 'ACTIVE', NOW(6), NOW(6) "
                + "FROM users WHERE username = 'root' AND school_id IS NULL", username);
        try {
            String token = loginReply(username, rootPassword).expect(200)
                    .at("/accessToken").asString();
            for (int i = 0; i < 15; i++) {
                get(token, "/api/v1/users/me").expect(200);
            }
            Reply refused = get(token, "/api/v1/users/me").error(429, "Too many requests");
            assertThat(refused.headers().firstValueAsLong("retry-after").orElse(0)).isBetween(1L, 60L);

            for (int i = 0; i < 3; i++) {
                loginReply(username, "Wrong@1234567").expect(401);
            }
            // Also the correct password must wait now
            loginReply(username, rootPassword).error(429, "Too many login attempts");
            // Another person at the same address does not
            loginReply("root", rootPassword).expect(200);
        } finally {
            db.update("DELETE FROM refresh_tokens WHERE user_id = "
                    + "(SELECT id FROM users WHERE username = ?)", username);
            db.update("DELETE FROM users WHERE username = ?", username);
        }
    }
}

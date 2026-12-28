package com.example.evergreenschool.api.support;

import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.MissingNode;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Real HTTP calls to the running backend with a real MySQL, so security, validation, SQL and
 * transactions are all the real ones. Every test class makes schools of its own, so no class
 * depends on another one or on the order.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
public abstract class ApiTest {

    public static final String PASSWORD = "Password@12345";
    protected static final long NOWHERE = 999_999_999L;

    private static final AtomicInteger NUMBERS = new AtomicInteger(100);
    private static final HttpClient HTTP = HttpClient.newHttpClient();
    private static volatile String rootToken;
    private static volatile int rootPort;

    @Value("${local.server.port}")
    protected int port;

    @Value("${test.root-password}")
    protected String rootPassword;

    @Autowired
    protected JdbcTemplate db;

    @Autowired
    protected JsonMapper mapper;

    // VALUES

    /** Different on every call, for names that must be unique. */
    public static int next() {
        return NUMBERS.incrementAndGet();
    }

    public static LocalDate today() {
        return LocalDate.now(ZoneId.of("Asia/Kolkata"));
    }

    /** Today, or the day before when today is the usual weekly off. */
    public static LocalDate lastWorkingDay() {
        LocalDate today = today();
        return today.getDayOfWeek() == DayOfWeek.SUNDAY ? today.minusDays(1) : today;
    }

    /** A JSON object from names and values. A value can be null. */
    public static Map<String, Object> body(Object... namesAndValues) {
        Map<String, Object> body = new LinkedHashMap<>();
        for (int i = 0; i < namesAndValues.length; i += 2) {
            body.put((String) namesAndValues[i], namesAndValues[i + 1]);
        }
        return body;
    }

    /** The same object with some values changed. */
    public static Map<String, Object> with(Map<String, Object> body, Object... changes) {
        Map<String, Object> changed = new LinkedHashMap<>(body);
        changed.putAll(body(changes));
        return changed;
    }

    // CALLS

    public Reply call(String token, String method, String path, Object body, String... headers) {
        HttpRequest.Builder request = HttpRequest.newBuilder(
                URI.create("http://localhost:" + port + path));
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        String text = body == null ? null
                : body instanceof String raw ? raw : mapper.writeValueAsString(body);
        if (text != null) {
            request.header("Content-Type", "application/json");
        }
        for (int i = 0; i < headers.length; i += 2) {
            request.setHeader(headers[i], headers[i + 1]);
        }
        request.method(method, text == null
                ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(text));
        try {
            HttpResponse<String> response =
                    HTTP.send(request.build(), HttpResponse.BodyHandlers.ofString());
            return new Reply(method + " " + path, response.statusCode(), response.headers(),
                    response.body(), parse(response.body()));
        } catch (IOException ex) {
            throw new AssertionError(method + " " + path + " got no answer", ex);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new AssertionError(ex);
        }
    }

    private JsonNode parse(String text) {
        try {
            return text == null || text.isBlank() ? MissingNode.getInstance() : mapper.readTree(text);
        } catch (RuntimeException notJson) {
            return MissingNode.getInstance();
        }
    }

    public Reply get(String token, String path) {
        return call(token, "GET", path, null);
    }

    public Reply post(String token, String path, Object body) {
        return call(token, "POST", path, body);
    }

    public Reply put(String token, String path, Object body) {
        return call(token, "PUT", path, body);
    }

    public Reply patch(String token, String path, Object body) {
        return call(token, "PATCH", path, body);
    }

    public Reply delete(String token, String path) {
        return call(token, "DELETE", path, null);
    }

    // LOGIN

    public Reply loginReply(String username, String password, String... cookies) {
        Reply csrf = get(null, "/api/auth/csrf").expect(200);
        String token = csrf.at("/token").asString();
        StringBuilder cookie = new StringBuilder("XSRF-TOKEN=" + token);
        for (String other : cookies) {
            cookie.append("; ").append(other);
        }
        return call(null, "POST", "/api/auth/login",
                body("username", username, "password", password),
                "X-XSRF-TOKEN", token, "Cookie", cookie.toString());
    }

    public String login(String username) {
        return loginReply(username, PASSWORD).expect(200).at("/accessToken").asString();
    }

    /** The IT admin, who may use every school. */
    public String root() {
        synchronized (ApiTest.class) {
            if (rootToken == null || rootPort != port) {
                rootToken = loginReply("root", rootPassword)
                        .expect(200).at("/accessToken").asString();
                rootPort = port;
            }
            return rootToken;
        }
    }

    protected static void forgetRootToken() {
        rootToken = null;
    }

    public static String cookie(Reply reply, String name) {
        return reply.headers().allValues("set-cookie").stream()
                .filter(cookie -> cookie.startsWith(name + "="))
                .map(cookie -> cookie.substring(0, cookie.indexOf(';')))
                .findFirst().orElse(null);
    }

    // DATABASE

    public long number(String sql, Object... values) {
        Long result = db.queryForObject(sql, Long.class, values);
        return result == null ? 0 : result;
    }

    // SAME MOMENT

    /** Starts all calls at the same moment and returns their answers. */
    protected static <T> List<T> together(List<Callable<T>> calls) throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService threads = Executors.newFixedThreadPool(calls.size());
        try {
            List<Future<T>> waiting = new ArrayList<>();
            for (Callable<T> call : calls) {
                waiting.add(threads.submit(() -> {
                    start.await();
                    return call.call();
                }));
            }
            start.countDown();
            List<T> results = new ArrayList<>();
            for (Future<T> result : waiting) {
                results.add(result.get());
            }
            return results;
        } finally {
            threads.shutdownNow();
        }
    }
}

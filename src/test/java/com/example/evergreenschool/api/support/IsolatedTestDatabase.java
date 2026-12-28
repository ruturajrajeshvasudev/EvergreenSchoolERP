package com.example.evergreenschool.api.support;

import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.Environment;
import org.springframework.core.env.MapPropertySource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Map;
import java.util.TimeZone;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Runs before every Spring context of the tests (see META-INF/spring.factories), so also
 * before a test that knows nothing about it. It refuses every database that is not clearly a
 * test database on this computer, and then builds that one again from db/new_installation.sql.
 */
public class IsolatedTestDatabase
        implements ApplicationContextInitializer<ConfigurableApplicationContext> {

    private static final Pattern SAFE_URL = Pattern.compile(
            "(jdbc:mysql://(?:localhost|127\\.0\\.0\\.1)(?::\\d+)?/)(evergreen_test[a-z0-9_]*)");

    private static boolean ready;

    @Override
    public void initialize(ConfigurableApplicationContext context) {
        // As in EvergreenschoolApplication.main
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Kolkata"));

        Environment environment = context.getEnvironment();
        String url = environment.getProperty("spring.datasource.url");
        Matcher safe = requireTestDatabase(url);

        // The first start needs it. A ROOT_PASSWORD of this computer must not reach the tests.
        context.getEnvironment().getPropertySources().addFirst(new MapPropertySource(
                "test-root-password",
                Map.of("ROOT_PASSWORD", environment.getRequiredProperty("test.root-password"))));

        synchronized (IsolatedTestDatabase.class) {
            if (!ready) {
                rebuild(safe.group(1), safe.group(2),
                        environment.getProperty("spring.datasource.username"),
                        environment.getProperty("spring.datasource.password"));
                ready = true;
            }
        }
    }

    public static Matcher requireTestDatabase(String url) {
        Matcher matcher = SAFE_URL.matcher(url == null ? "" : url);
        if (!matcher.matches()) {
            throw new IllegalStateException("The tests delete their database, so they only run on "
                    + "a local one with a name that starts with evergreen_test. Refused: " + url);
        }
        return matcher;
    }

    private static void rebuild(String server, String name, String user, String password) {
        try (Connection connection = DriverManager.getConnection(server, user, password);
             Statement statement = connection.createStatement()) {
            statement.execute("DROP DATABASE IF EXISTS `" + name + "`");
            statement.execute("CREATE DATABASE `" + name + "`");
            statement.execute("USE `" + name + "`");
            runScript(statement, Files.readString(Path.of("db", "new_installation.sql")));
        } catch (SQLException | IOException ex) {
            throw new IllegalStateException("The test database could not be made. The tests need a "
                    + "local MySQL 8, see docs/testing.md. Reason: " + ex.getMessage(), ex);
        }
    }

    // Understands DELIMITER, which only the mysql command knows
    private static void runScript(Statement statement, String script) throws SQLException {
        String delimiter = ";";
        StringBuilder sql = new StringBuilder();
        for (String line : script.split("\n")) {
            if (line.startsWith("DELIMITER ")) {
                delimiter = line.substring("DELIMITER ".length()).strip();
                continue;
            }
            if (sql.isEmpty() && (line.isBlank() || line.startsWith("--"))) {
                continue;
            }
            sql.append(line).append('\n');
            String text = sql.toString().stripTrailing();
            if (text.endsWith(delimiter)) {
                statement.execute(text.substring(0, text.length() - delimiter.length()));
                sql.setLength(0);
            }
        }
    }
}

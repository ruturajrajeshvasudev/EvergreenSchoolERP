package com.example.evergreenschool;

import com.example.evergreenschool.repository.UserRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.boot.security.autoconfigure.UserDetailsServiceAutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.TimeZone;

@Slf4j
// Without the exclusion Spring makes a user that nobody can use, and logs its password
@SpringBootApplication(exclude = UserDetailsServiceAutoConfiguration.class)
@ConfigurationPropertiesScan
public class EvergreenschoolApplication {

    public static void main(String[] args) {

        // Dates and times are Indian, also on a server that runs in another time zone.
        // The database connection does the same, see application.properties.
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Kolkata"));

        SpringApplication.run(EvergreenschoolApplication.class, args);
    }

    @Bean
    public CommandLineRunner initializeRootUser(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            @Value("${ROOT_PASSWORD:}") String rootPassword) {

        return args -> {

            var rootPasswordHash = userRepository.findPasswordHashByUsername("root");

            if (rootPasswordHash.isPresent()) {

                if (passwordEncoder.matches("root", rootPasswordHash.get())) {
                    log.warn("The root user still has the default password 'root'. "
                            + "Please change it before going live.");
                }
                return;
            }

            // Only on the first start with an empty database
            if (rootPassword.isBlank()) {
                throw new IllegalStateException("There is no root user yet. Set the environment "
                        + "variable ROOT_PASSWORD to the password it should get, and start again.");
            }

            userRepository.createUser(
                    null,
                    "Ruturaj",
                    "Vasudev",
                    "root",
                    null,
                    null,
                    passwordEncoder.encode(rootPassword),
                    null
            );
        };
    }
}
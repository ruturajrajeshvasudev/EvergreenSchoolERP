package com.example.evergreenschool;

import com.example.evergreenschool.repository.UserRepository;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.security.crypto.password.PasswordEncoder;

@SpringBootApplication
public class EvergreenschoolApplication {

    public static void main(String[] args) {
        SpringApplication.run(EvergreenschoolApplication.class, args);
    }

    @Bean
    public CommandLineRunner initializeRootUser(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder) {

        System.out.println("Inside initializeRootUser... ");
        return args -> {

            if (userRepository.existsByUsername("root") > 0) {
                return;
            }

            userRepository.createUser(
                    null,
                    "Ruturaj",
                    "Vasudev",
                    "root",
                    null,
                    null,
                    passwordEncoder.encode("root"),
                    null
            );
        };
    }
}
package com.example.evergreenschool.config;

import com.example.evergreenschool.security.QueuedPasswordEncoder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

@Configuration
public class PasswordConfig {

    // Half of the processors, so that the others stay free for everybody who is
    // logged in already

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new QueuedPasswordEncoder(
                new BCryptPasswordEncoder(12),
                Math.max(1, Runtime.getRuntime().availableProcessors() / 2),
                20
        );
    }
}

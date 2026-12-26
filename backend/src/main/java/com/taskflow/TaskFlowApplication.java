package com.taskflow;

import java.util.List;
import java.util.TimeZone;
import java.util.stream.Stream;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.core.env.Environment;
import org.springframework.util.StringUtils;

@SpringBootApplication
public class TaskFlowApplication {

    public static void main(String[] args) {
        // The PostgreSQL driver sends the JVM's zone to the server, and postgres:18 rejects "Europe/Kiev", which
        // Windows can report.
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        application().run(args);
    }

    static SpringApplication application() {
        SpringApplication application = new SpringApplication(TaskFlowApplication.class);
        // Without this, Spring Boot keeps an unresolved ${DB_URL} as literal text and fails later with an unclear error.
        application.addInitializers(context -> requireSettings(context.getEnvironment()));
        return application;
    }

    private static void requireSettings(Environment environment) {
        List<String> missing = Stream.of("DB_URL", "DB_USERNAME", "DB_PASSWORD", "OIDC_ISSUER", "OIDC_JWKS")
                .filter(setting -> !StringUtils.hasText(environment.getProperty(setting)))
                .toList();
        if (!missing.isEmpty()) {
            throw new IllegalStateException("These required settings are missing or blank: " + missing);
        }
    }
}

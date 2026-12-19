package com.taskflow;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class TaskFlowApplication {

    public static void main(String[] args) {
        SpringApplication application = new SpringApplication(TaskFlowApplication.class);
        // Without this, Spring Boot keeps an unresolved ${DB_URL} as literal text and fails later with an unclear error.
        application.addInitializers(context ->
                context.getEnvironment().setRequiredProperties("DB_URL", "DB_USERNAME", "DB_PASSWORD"));
        application.run(args);
    }
}

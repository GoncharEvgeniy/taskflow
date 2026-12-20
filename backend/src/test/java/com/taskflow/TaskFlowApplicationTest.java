package com.taskflow;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.TimeZone;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.SpringBootApplication;

class TaskFlowApplicationTest {

    @Test
    @DisplayName("T001: TaskFlowApplication is the Spring Boot application class")
    void isSpringBootApplication() {
        assertThat(TaskFlowApplication.class).hasAnnotation(SpringBootApplication.class);
    }

    @Test
    @DisplayName("main uses UTC, because postgres:18 rejects the Europe/Kiev that Windows can report")
    void usesUtc() {
        TimeZone original = TimeZone.getDefault();
        TimeZone.setDefault(TimeZone.getTimeZone("Europe/Kiev"));
        try {
            // The blank settings stop the startup before it needs a database.
            assertThatThrownBy(() -> TaskFlowApplication.main(new String[] {
                "--spring.config.location=classpath:/application.yaml",
                "--DB_URL=", "--DB_USERNAME=", "--DB_PASSWORD="
            })).isInstanceOf(RuntimeException.class);

            assertThat(TimeZone.getDefault().getID()).isEqualTo("UTC");
        } finally {
            TimeZone.setDefault(original);
        }
    }
}

package com.taskflow;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.SpringBootApplication;

class TaskFlowApplicationTest {

    @Test
    @DisplayName("T001: TaskFlowApplication is the Spring Boot application class")
    void isSpringBootApplication() {
        assertThat(TaskFlowApplication.class).hasAnnotation(SpringBootApplication.class);
    }
}

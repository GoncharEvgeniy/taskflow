package com.taskflow;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgresTestConfiguration.class)
@Transactional
class ApplicationIT {

    private static final long DEFAULT_USER_ID = 1;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private MockMvc mockMvc;

    @Test
    @DisplayName("T005: the migration creates the default user with id 1 and the next user gets id 2")
    void createsDefaultUser() {
        assertThat(jdbc.queryForList("select id from app_user", Long.class)).containsExactly(DEFAULT_USER_ID);

        Long nextId = jdbc.queryForObject("insert into app_user default values returning id", Long.class);

        assertThat(nextId).isEqualTo(2);
    }

    @ParameterizedTest(name = "{0} / {1}")
    @CsvSource({"Website, website", "Überblick, ÜBERBLICK", "Проект, ПРОЕКТ", "ΟΔΟΣ, οδος", "İstanbul, istanbul"})
    @DisplayName("AC-001-08: the same owner cannot have two names that differ only in case")
    void rejectsSameNameForSameOwner(String name, String sameNameInOtherCase) {
        insertProject(DEFAULT_USER_ID, name);

        assertThatThrownBy(() -> insertProject(DEFAULT_USER_ID, sameNameInOtherCase))
                .isInstanceOf(DuplicateKeyException.class)
                .hasMessageContaining("project_owner_name_uq");
    }

    @ParameterizedTest(name = "{0} / {1}")
    @CsvSource({"Website, website", "Überblick, ÜBERBLICK", "Проект, ПРОЕКТ", "ΟΔΟΣ, οδος", "İstanbul, istanbul"})
    @DisplayName("AC-001-08: another owner can use the same name")
    void acceptsSameNameForAnotherOwner(String name, String sameNameInOtherCase) {
        // An explicit id, because a rollback does not return generated ids and createsDefaultUser expects id 2.
        long otherOwnerId = 1000;
        jdbc.update("insert into app_user (id) values (?)", otherOwnerId);
        insertProject(DEFAULT_USER_ID, name);

        assertThatCode(() -> insertProject(otherOwnerId, sameNameInOtherCase)).doesNotThrowAnyException();
    }

    @ParameterizedTest
    @ValueSource(strings = {"liveness", "readiness"})
    @DisplayName("T005: liveness and readiness report UP")
    void reportsUp(String probe) throws Exception {
        mockMvc.perform(get("/actuator/health/{probe}", probe))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"DB_URL", "DB_USERNAME", "DB_PASSWORD"})
    @DisplayName("T005: startup fails with a message naming the setting that is not set")
    void failsWhenSettingIsMissing(String missing) {
        assertStartupNames(missing, settingsWithout(missing).toArray(String[]::new));
    }

    @ParameterizedTest(name = "{0}=\"{1}\"")
    @CsvSource({"DB_URL, ''", "DB_URL, '   '", "DB_USERNAME, ''", "DB_PASSWORD, ''"})
    @DisplayName("T005: startup fails with a message naming a setting that is set but blank")
    void failsWhenSettingIsBlank(String blank, String value) {
        assertStartupNames(
                blank,
                Stream.concat(settingsWithout(blank), Stream.of("--" + blank + "=" + value))
                        .toArray(String[]::new));
    }

    private static Stream<String> settingsWithout(String name) {
        // Nothing listens on port 1, so a missing check cannot reach a real database.
        return Stream.of(
                        "--DB_URL=jdbc:postgresql://localhost:1/unused",
                        "--DB_USERNAME=unused",
                        "--DB_PASSWORD=unused")
                .filter(setting -> !setting.startsWith("--" + name + "="));
    }

    private static void assertStartupNames(String setting, String... settings) {
        // Only the packaged settings and these arguments, so that the developer's own settings play no part.
        StandardEnvironment environment = new StandardEnvironment();
        environment.getPropertySources().remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME);
        SpringApplication application = TaskFlowApplication.application();
        application.setEnvironment(environment);
        String[] args = Stream.concat(
                        Stream.of("--spring.config.location=classpath:/application.yaml"), Stream.of(settings))
                .toArray(String[]::new);

        assertThatThrownBy(() -> application.run(args).close())
                .hasMessageContaining("required")
                .hasMessageContaining("[" + setting + "]");
    }

    private void insertProject(long ownerId, String name) {
        jdbc.update("insert into project (owner_id, name, created_at) values (?, ?, now())", ownerId, name);
    }
}

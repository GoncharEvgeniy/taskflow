package com.taskflow;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.configuration.FluentConfiguration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** Has its own database, because it needs one that is still at an older version. */
@Testcontainers
class MigrationIT {

    @Container
    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:18");

    private JdbcTemplate jdbc;

    @BeforeEach
    void emptyDatabase() {
        jdbc = new JdbcTemplate(new DriverManagerDataSource(
                POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword()));
        flyway().cleanDisabled(false).load().clean();
    }

    @Test
    @DisplayName("T005: the migrations create the default user with id 1 and the next user gets id 2")
    void createsDefaultUser() {
        flyway().load().migrate();

        assertThat(jdbc.queryForList("select id from app_user", Long.class)).containsExactly(1L);
        assertThat(insertUser("someone")).isEqualTo(2);
    }

    @Test
    @DisplayName("AC-004-28: projects from before the login belong to alice and are otherwise unchanged")
    void givesOlderProjectsToAlice() {
        flyway().target("2").load().migrate();
        jdbc.update("insert into project (owner_id, name, description, created_at) values "
                + "(1, 'Website', E'Line one\\nline two', now()), (1, 'Mobile', null, now() - interval '1 day')");
        var before = jdbc.queryForList("select * from project order by id");

        flyway().load().migrate();

        assertThat(jdbc.queryForObject("select subject from app_user where id = 1", String.class))
                .isEqualTo(SignedInAsAlice.SUBJECT);
        assertThat(jdbc.queryForList("select * from project order by id")).hasSize(2).isEqualTo(before);
    }

    @Test
    @DisplayName("AC-004-07: a user has exactly one subject of up to 255 characters, and shares it with nobody")
    void restrictsSubject() {
        flyway().load().migrate();
        insertUser("a".repeat(255));

        assertThatThrownBy(() -> insertUser("a".repeat(255)))
                .isInstanceOf(DuplicateKeyException.class)
                .hasMessageContaining("app_user_subject_uq");
        assertThatThrownBy(() -> insertUser("a".repeat(256))).isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> insertUser(null)).isInstanceOf(DataIntegrityViolationException.class);
    }

    private long insertUser(String subject) {
        return jdbc.queryForObject(
                "insert into app_user (subject) values (?) returning id", Long.class, subject);
    }

    private static FluentConfiguration flyway() {
        return Flyway.configure()
                .dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
    }
}

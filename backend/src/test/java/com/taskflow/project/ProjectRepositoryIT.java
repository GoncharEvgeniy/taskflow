package com.taskflow.project;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.taskflow.PostgresTestConfiguration;
import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

@DataJpaTest
@Import(PostgresTestConfiguration.class)
class ProjectRepositoryIT {

    private static final long OWNER_ID = 1;
    private static final long OTHER_OWNER_ID = 1000;
    private static final Instant EARLIER = Instant.parse("2026-01-01T10:00:00Z");
    private static final Instant LATER = Instant.parse("2026-01-02T10:00:00Z");

    @Autowired
    private ProjectRepository repository;

    @Autowired
    private TestEntityManager entityManager;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    @DisplayName("AC-001-02: only the owner's projects are listed, newest first, with ties ordered by id")
    void listsOwnersProjectsNewestFirst() {
        jdbc.update("insert into app_user (id, subject) values (?, 'someone-else')", OTHER_OWNER_ID);
        // The newest is saved first, so ordering by id alone would give a different result.
        save(OWNER_ID, "Newest", LATER);
        save(OWNER_ID, "Tie, lower id", EARLIER);
        save(OWNER_ID, "Tie, higher id", EARLIER);
        save(OTHER_OWNER_ID, "Someone else's", LATER);

        assertThat(repository.findByOwnerIdOrderByCreatedAtDescIdDesc(OWNER_ID))
                .extracting(Project::getName)
                .containsExactly("Newest", "Tie, higher id", "Tie, lower id");
    }

    @Test
    @DisplayName("T013: a saved project is read back with the same values")
    void readsBackSavedValues() {
        Project saved = repository.saveAndFlush(new Project(OWNER_ID, "Website", "First line\nsecond line", EARLIER));
        entityManager.clear();

        Project found = repository.findById(saved.getId()).orElseThrow();

        assertThat(found).isNotSameAs(saved);
        assertThat(found.getOwnerId()).isEqualTo(OWNER_ID);
        assertThat(found.getName()).isEqualTo("Website");
        assertThat(found.getDescription()).isEqualTo("First line\nsecond line");
        assertThat(found.getCreatedAt()).isEqualTo(EARLIER);
    }

    @Test
    @DisplayName("AC-001-08: a duplicate name is refused on insert")
    void refusesDuplicateNameOnInsert() {
        save(OWNER_ID, "Website", EARLIER);

        assertThatThrownBy(() -> save(OWNER_ID, "website", LATER))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("project_owner_name_uq");
    }

    @Test
    @DisplayName("AC-001-13: a duplicate name is refused on update")
    void refusesDuplicateNameOnUpdate() {
        save(OWNER_ID, "Website", EARLIER);
        Project mobile = save(OWNER_ID, "Mobile", LATER);

        mobile.update("website", null);

        assertThatThrownBy(() -> repository.saveAndFlush(mobile))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("project_owner_name_uq");
    }

    @Test
    @DisplayName("AC-001-14: a project can change only the case of its own name")
    void changesCaseOfOwnName() {
        Project project = save(OWNER_ID, "website", EARLIER);

        project.update("Website", null);
        repository.saveAndFlush(project);
        entityManager.clear();

        assertThat(repository.findById(project.getId()).orElseThrow().getName()).isEqualTo("Website");
    }

    @Test
    @DisplayName("AC-001-20: the name of a deleted project can be used again")
    void reusesNameOfDeletedProject() {
        Project deleted = save(OWNER_ID, "Website", EARLIER);
        repository.delete(deleted);
        repository.flush();

        Project created = save(OWNER_ID, "Website", LATER);

        assertThat(repository.findByOwnerIdOrderByCreatedAtDescIdDesc(OWNER_ID))
                .extracting(Project::getId)
                .containsExactly(created.getId());
    }

    private Project save(long ownerId, String name, Instant createdAt) {
        return repository.saveAndFlush(new Project(ownerId, name, null, createdAt));
    }
}

package com.taskflow.project;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.taskflow.user.CurrentUser;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.sql.SQLException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;

@ExtendWith(MockitoExtension.class)
class ProjectServiceTest {

    // Not the default user's id, so a hard-coded 1 in the service would fail.
    private static final long USER_ID = 7;
    private static final long PROJECT_ID = 42;
    private static final Instant CREATED_AT = Instant.parse("2026-01-01T10:00:00Z");

    @Mock
    private ProjectRepository repository;

    @Mock
    private CurrentUser currentUser;

    private final SimpleMeterRegistry registry = new SimpleMeterRegistry();

    private ProjectService service;

    @BeforeEach
    void setUp() {
        when(currentUser.id()).thenReturn(USER_ID);
        service = new ProjectService(repository, currentUser, registry);
    }

    @Test
    @DisplayName("AC-001-02: listing returns the current user's projects in the repository's order")
    void listsCurrentUsersProjects() {
        Project newer = new Project(USER_ID, "Newer", null, Instant.parse("2026-01-02T10:00:00Z"));
        Project older = new Project(USER_ID, "Older", null, Instant.parse("2026-01-01T10:00:00Z"));
        when(repository.findByOwnerIdOrderByCreatedAtDescIdDesc(USER_ID)).thenReturn(List.of(newer, older));

        assertThat(service.list()).containsExactly(newer, older);
    }

    @Test
    @DisplayName("AC-001-03: creating saves the owner, name, description and creation time")
    void createsProject() {
        Project stored = new Project(USER_ID, "Website", "New company site", Instant.now());
        when(repository.saveAndFlush(any())).thenReturn(stored);
        // PostgreSQL keeps microseconds, so a finer time would change between the create and the next read.
        Instant before = Instant.now().truncatedTo(ChronoUnit.MICROS);

        Project result = service.create(new ProjectRequest("Website", "New company site"));

        Instant after = Instant.now();
        ArgumentCaptor<Project> captor = ArgumentCaptor.forClass(Project.class);
        verify(repository).saveAndFlush(captor.capture());
        Project saved = captor.getValue();
        assertThat(saved.getOwnerId()).isEqualTo(USER_ID);
        assertThat(saved.getName()).isEqualTo("Website");
        assertThat(saved.getDescription()).isEqualTo("New company site");
        assertThat(saved.getCreatedAt())
                .isBetween(before, after)
                .isEqualTo(saved.getCreatedAt().truncatedTo(ChronoUnit.MICROS));
        assertThat(result).isSameAs(stored);
    }

    @Test
    @DisplayName("AC-001-08: a violation of the name index is reported as a taken name")
    void reportsTakenName() {
        DataIntegrityViolationException violation = violationOf("project_owner_name_uq");
        when(repository.saveAndFlush(any())).thenThrow(violation);

        assertThatThrownBy(() -> service.create(new ProjectRequest("Website", null)))
                .isInstanceOf(ProjectNameTakenException.class)
                .hasCause(violation);
    }

    @ParameterizedTest
    @MethodSource("otherDatabaseErrors")
    @DisplayName("AC-001-24: any other database error is passed on, not reported as a taken name")
    void passesOnOtherDatabaseErrors(DataAccessException error) {
        when(repository.saveAndFlush(any())).thenThrow(error);

        assertThatThrownBy(() -> service.create(new ProjectRequest("Website", null))).isSameAs(error);
    }

    static Stream<DataAccessException> otherDatabaseErrors() {
        return Stream.of(
                violationOf("project_owner_id_fkey"),
                violationOf(null),
                new DataIntegrityViolationException("No constraint details"),
                new DataAccessResourceFailureException("Connection lost"));
    }

    @Test
    @DisplayName("AC-003-06, AC-003-09: the number of projects created starts at 0 and counts a saved project")
    void countsCreatedProject() {
        when(repository.saveAndFlush(any())).thenAnswer(call -> call.getArgument(0));
        assertThat(creations()).isZero();

        service.create(new ProjectRequest("Website", null));

        assertThat(creations()).isEqualTo(1);
    }

    @Test
    @DisplayName("AC-003-07: a project that cannot be saved is not counted")
    void doesNotCountFailedCreate() {
        when(repository.saveAndFlush(any()))
                .thenThrow(
                        violationOf("project_owner_name_uq"), new DataAccessResourceFailureException("Connection lost"));

        assertThatThrownBy(() -> service.create(new ProjectRequest("Website", null)))
                .isInstanceOf(ProjectNameTakenException.class);
        assertThatThrownBy(() -> service.create(new ProjectRequest("Website", null)))
                .isInstanceOf(DataAccessResourceFailureException.class);

        assertThat(creations()).isZero();
    }

    @Test
    @DisplayName("AC-001-11: renaming saves the new name and keeps the description, owner and creation time")
    void renamesProject() {
        Project project = existingProject();
        when(repository.saveAndFlush(project)).thenReturn(project);

        Project result = service.update(PROJECT_ID, new ProjectRequest("Web shop", "New company site"));

        verify(repository).saveAndFlush(project);
        assertThat(result).isSameAs(project);
        assertThat(result.getName()).isEqualTo("Web shop");
        assertThat(result.getDescription()).isEqualTo("New company site");
        assertThat(result.getOwnerId()).isEqualTo(USER_ID);
        assertThat(result.getCreatedAt()).isEqualTo(CREATED_AT);
    }

    @Test
    @DisplayName("AC-001-13: renaming to a name that violates the name index is reported as a taken name")
    void reportsTakenNameOnUpdate() {
        Project project = existingProject();
        DataIntegrityViolationException violation = violationOf("project_owner_name_uq");
        when(repository.saveAndFlush(project)).thenThrow(violation);

        assertThatThrownBy(() -> service.update(PROJECT_ID, new ProjectRequest("Mobile", null)))
                .isInstanceOf(ProjectNameTakenException.class)
                .hasCause(violation);
    }

    @Test
    @DisplayName("AC-001-13: updates of one owner's projects wait for each other, so that they cannot deadlock")
    void locksOwnerBeforeUpdating() {
        Project project = existingProject();
        when(repository.saveAndFlush(project)).thenReturn(project);

        service.update(PROJECT_ID, new ProjectRequest("Web shop", null));

        InOrder order = inOrder(repository);
        order.verify(repository).lockOwner(USER_ID);
        order.verify(repository).findByIdAndOwnerId(PROJECT_ID, USER_ID);
        order.verify(repository).saveAndFlush(project);
    }

    @Test
    @DisplayName("AC-001-21: updating a missing project or another owner's project is reported as not found")
    void reportsMissingProjectOnUpdate() {
        // The query includes the owner, so both cases look the same to the service: nothing is found.
        when(repository.findByIdAndOwnerId(PROJECT_ID, USER_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.update(PROJECT_ID, new ProjectRequest("Web shop", null)))
                .isInstanceOf(ProjectNotFoundException.class);

        verify(repository, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("AC-001-21: a project deleted while it is being updated is reported as not found")
    void reportsProjectDeletedDuringUpdate() {
        Project project = existingProject();
        OptimisticLockingFailureException error = new OptimisticLockingFailureException("No row was updated");
        when(repository.saveAndFlush(project)).thenThrow(error);

        assertThatThrownBy(() -> service.update(PROJECT_ID, new ProjectRequest("Web shop", null)))
                .isInstanceOf(ProjectNotFoundException.class)
                .hasCause(error);
    }

    @Test
    @DisplayName("AC-001-25: changing only the description keeps the name")
    void changesDescription() {
        Project project = existingProject();
        when(repository.saveAndFlush(project)).thenReturn(project);

        Project result = service.update(PROJECT_ID, new ProjectRequest("Website", "Relaunch in spring"));

        verify(repository).saveAndFlush(project);
        assertThat(result.getName()).isEqualTo("Website");
        assertThat(result.getDescription()).isEqualTo("Relaunch in spring");
    }

    @Test
    @DisplayName("AC-001-26: clearing the description removes it")
    void removesDescription() {
        Project project = existingProject();
        when(repository.saveAndFlush(project)).thenReturn(project);

        Project result = service.update(PROJECT_ID, new ProjectRequest("Website", ""));

        verify(repository).saveAndFlush(project);
        assertThat(result.getName()).isEqualTo("Website");
        assertThat(result.getDescription()).isNull();
    }

    @Test
    @DisplayName("AC-001-17: deleting removes the current user's project")
    void deletesProject() {
        Project project = existingProject();

        service.delete(PROJECT_ID);

        verify(repository).delete(project);
    }

    @Test
    @DisplayName("AC-001-21: deleting a missing project or another owner's project is reported as not found")
    void reportsMissingProjectOnDelete() {
        // The query includes the owner, so both cases look the same to the service: nothing is found.
        when(repository.findByIdAndOwnerId(PROJECT_ID, USER_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.delete(PROJECT_ID)).isInstanceOf(ProjectNotFoundException.class);

        verify(repository, never()).delete(any());
    }

    @Test
    @DisplayName("AC-001-21: a project deleted by another request at the same time is reported as not found")
    void reportsProjectDeletedDuringDelete() {
        Project project = existingProject();
        OptimisticLockingFailureException error = new OptimisticLockingFailureException("No row was deleted");
        doThrow(error).when(repository).delete(project);

        assertThatThrownBy(() -> service.delete(PROJECT_ID))
                .isInstanceOf(ProjectNotFoundException.class)
                .hasCause(error);
    }

    /** A stored project that the repository finds only for the current user. */
    private double creations() {
        return registry.get("taskflow.project.creations").counter().count();
    }

    private Project existingProject() {
        Project project = new Project(USER_ID, "Website", "New company site", CREATED_AT);
        when(repository.findByIdAndOwnerId(PROJECT_ID, USER_ID)).thenReturn(Optional.of(project));
        return project;
    }

    /** The same exceptions that Spring and Hibernate raise when PostgreSQL refuses a row. */
    private static DataIntegrityViolationException violationOf(String constraintName) {
        return new DataIntegrityViolationException(
                "Refused", new ConstraintViolationException("Refused", new SQLException(), constraintName));
    }
}

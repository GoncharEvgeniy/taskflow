package com.taskflow.project;

import com.taskflow.user.CurrentUser;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ProjectService {

    private static final String NAME_INDEX = "project_owner_name_uq";

    private final ProjectRepository repository;
    private final CurrentUser currentUser;
    private final Counter projectsCreated;

    public ProjectService(ProjectRepository repository, CurrentUser currentUser, MeterRegistry registry) {
        this.repository = repository;
        this.currentUser = currentUser;
        // Not "taskflow.projects.created": Prometheus reserves that ending, so it would be cut off.
        this.projectsCreated = Counter.builder("taskflow.project.creations")
                .description("Projects created since the backend started")
                .register(registry);
    }

    public List<Project> list() {
        return repository.findByOwnerIdOrderByCreatedAtDescIdDesc(currentUser.id());
    }

    public Project create(ProjectRequest request) {
        // PostgreSQL keeps microseconds, so a finer time would differ from the one read back later.
        Instant createdAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
        Project project = save(new Project(currentUser.id(), request.name(), request.description(), createdAt));
        projectsCreated.increment();
        return project;
    }

    /** Transactional, so that the lock on the owner is kept until the new name is saved. */
    @Transactional
    public Project update(long id, ProjectRequest request) {
        repository.lockOwner(currentUser.id());
        Project project = find(id);
        project.update(request.name(), request.description());
        try {
            return save(project);
        } catch (OptimisticLockingFailureException ex) {
            // Another request deleted the project after it was found.
            throw new ProjectNotFoundException(ex);
        }
    }

    public void delete(long id) {
        Project project = find(id);
        try {
            repository.delete(project);
        } catch (OptimisticLockingFailureException ex) {
            // Another request deleted the project after it was found.
            throw new ProjectNotFoundException(ex);
        }
    }

    private Project find(long id) {
        return repository.findByIdAndOwnerId(id, currentUser.id()).orElseThrow(ProjectNotFoundException::new);
    }

    /** Only the index can pick one winner when two requests use the same name at once, so there is no check before. */
    private Project save(Project project) {
        try {
            return repository.saveAndFlush(project);
        } catch (DataIntegrityViolationException ex) {
            if (ex.getCause() instanceof ConstraintViolationException violation
                    && NAME_INDEX.equals(violation.getConstraintName())) {
                throw new ProjectNameTakenException(ex);
            }
            throw ex;
        }
    }
}

package com.taskflow.project;

import com.taskflow.user.CurrentUser;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

@Service
public class ProjectService {

    private static final String NAME_INDEX = "project_owner_name_uq";

    private final ProjectRepository repository;
    private final CurrentUser currentUser;

    public ProjectService(ProjectRepository repository, CurrentUser currentUser) {
        this.repository = repository;
        this.currentUser = currentUser;
    }

    public List<Project> list() {
        return repository.findByOwnerIdOrderByCreatedAtDescIdDesc(currentUser.id());
    }

    public Project create(ProjectRequest request) {
        // PostgreSQL keeps microseconds, so a finer time would differ from the one read back later.
        Instant createdAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
        return save(new Project(currentUser.id(), request.name(), request.description(), createdAt));
    }

    public Project update(long id, ProjectRequest request) {
        Project project = find(id);
        project.update(request.name(), request.description());
        return save(project);
    }

    public void delete(long id) {
        repository.delete(find(id));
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

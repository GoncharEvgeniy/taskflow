package com.taskflow.project;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ProjectRepository extends JpaRepository<Project, Long> {

    List<Project> findByOwnerIdOrderByCreatedAtDescIdDesc(long ownerId);

    Optional<Project> findByIdAndOwnerId(long id, long ownerId);
}

package com.taskflow.project;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface ProjectRepository extends JpaRepository<Project, Long> {

    List<Project> findByOwnerIdOrderByCreatedAtDescIdDesc(long ownerId);

    Optional<Project> findByIdAndOwnerId(long id, long ownerId);

    /**
     * Makes other updates of this owner's projects wait until the transaction ends. Without it, two projects renamed to
     * each other's names at the same time would each wait for the other's old name, and PostgreSQL would cancel one.
     * NO KEY lets projects be created meanwhile, because an insert only needs to know that the owner exists.
     */
    @Query(value = "select id from app_user where id = :ownerId for no key update", nativeQuery = true)
    Long lockOwner(long ownerId);
}

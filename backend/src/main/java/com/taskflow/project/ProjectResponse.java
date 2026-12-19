package com.taskflow.project;

import java.time.Instant;

/** A project as the API returns it. */
public record ProjectResponse(long id, String name, String description, Instant createdAt) {

    static ProjectResponse from(Project project) {
        return new ProjectResponse(
                project.getId(), project.getName(), project.getDescription(), project.getCreatedAt());
    }
}

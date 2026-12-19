package com.taskflow.project;

/** The owner already has a project with this name, ignoring case. */
public class ProjectNameTakenException extends RuntimeException {

    public ProjectNameTakenException(Throwable cause) {
        super("Name is already in use", cause);
    }
}

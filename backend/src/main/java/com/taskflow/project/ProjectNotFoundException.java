package com.taskflow.project;

/** The project does not exist, or belongs to another user. */
public class ProjectNotFoundException extends RuntimeException {

    public ProjectNotFoundException() {
        this(null);
    }

    public ProjectNotFoundException(Throwable cause) {
        super("This project no longer exists", cause);
    }
}

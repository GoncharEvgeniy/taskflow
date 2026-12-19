package com.taskflow.user;

import org.springframework.stereotype.Component;

/** The user making the request. Until feature 004 adds login, that is always the default user. */
@Component
public class CurrentUser {

    // Inserted by the first migration.
    private static final long DEFAULT_USER_ID = 1;

    public long id() {
        return DEFAULT_USER_ID;
    }
}

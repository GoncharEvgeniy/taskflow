package com.taskflow.user;

import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

/** The user making the request. A user's first request adds them to the database. */
@Component
public class CurrentUser {

    private final JdbcClient jdbc;

    public CurrentUser(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public long id() {
        // The name of a token's user is its "sub" claim: a permanent id, unlike the username.
        String subject = SecurityContextHolder.getContext().getAuthentication().getName();
        return find(subject).orElseGet(() -> add(subject));
    }

    private long add(String subject) {
        // Another first request can add the same user in the meantime, so a conflict is not an error.
        jdbc.sql("insert into app_user (subject) values (:subject) on conflict (subject) do nothing")
                .param("subject", subject)
                .update();
        return find(subject).orElseThrow();
    }

    private Optional<Long> find(String subject) {
        return jdbc.sql("select id from app_user where subject = :subject")
                .param("subject", subject)
                .query(Long.class)
                .optional();
    }
}

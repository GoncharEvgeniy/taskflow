package com.taskflow.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.taskflow.PostgresTestConfiguration;
import com.taskflow.SignedInAsAlice;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.LockSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest
@AutoConfigureMockMvc
@Import({PostgresTestConfiguration.class, SignedInAsAlice.class})
class CurrentUserIT {

    private static final Map<String, Object> ALICE = Map.of("id", 1L, "subject", SignedInAsAlice.SUBJECT);

    @Autowired
    private CurrentUser currentUser;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @AfterEach
    void signOut() {
        SecurityContextHolder.clearContext();
        // Other test classes can share this database.
        jdbc.update("delete from app_user where id <> 1");
    }

    @Test
    @DisplayName("AC-004-28: alice is the user who owns the projects from before the login")
    void recognisesAlice() {
        assertThat(idOf(SignedInAsAlice.SUBJECT)).isEqualTo(1);

        assertThat(users()).containsExactly(ALICE);
    }

    @Test
    @DisplayName("AC-004-04: a user is added with the first request and recognised from then on")
    void addsNewUserOnce() {
        long id = idOf("new-user");

        assertThat(idOf("new-user")).isEqualTo(id);
        assertThat(idOf("another-user")).isNotEqualTo(id);
        assertThat(users()).hasSize(3).contains(ALICE, Map.of("id", id, "subject", "new-user"));
    }

    @Test
    @DisplayName("AC-004-04: two first requests at the same time get the same user")
    void addsNewUserOnceForSimultaneousRequests() throws Exception {
        try (ExecutorService executor = Executors.newSingleThreadExecutor()) {
            Future<Long> second = new TransactionTemplate(transactionManager).execute(status -> {
                jdbc.update("insert into app_user (id, subject) values (1000, 'new-user')");
                // Does not see the first request's user yet, so it tries to add the same one.
                Future<Long> started = executor.submit(() -> idOf("new-user"));
                waitForBlockedRequest();
                return started;
            });

            assertThat(second.get(10, TimeUnit.SECONDS)).isEqualTo(1000);
        }
    }

    @Test
    @DisplayName("AC-004-25: only the permanent id is stored, not the username or the email address")
    void storesOnlyTheSubject() throws Exception {
        mockMvc.perform(get("/api/v1/projects").with(jwt().jwt(token -> token.subject("new-user")
                        .claim("preferred_username", "carol")
                        .claim("email", "carol@example.com"))))
                .andExpect(status().isOk());

        assertThat(users()).hasSize(2).allSatisfy(user -> assertThat(user).containsOnlyKeys("id", "subject"));
        assertThat(users().toString()).contains("new-user").doesNotContain("carol");
    }

    private long idOf(String subject) {
        Jwt token = Jwt.withTokenValue("token").header("alg", "RS256").subject(subject).build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(token));
        return currentUser.id();
    }

    private List<Map<String, Object>> users() {
        return jdbc.queryForList("select * from app_user order by id");
    }

    private void waitForBlockedRequest() {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (!jdbc.queryForObject("select exists (select from pg_locks where not granted)", Boolean.class)) {
            assertThat(System.nanoTime() - deadline).as("the second request should wait for the first").isNegative();
            LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(10));
        }
    }
}

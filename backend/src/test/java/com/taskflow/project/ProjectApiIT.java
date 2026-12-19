package com.taskflow.project;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.taskflow.PostgresTestConfiguration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.json.JsonMapper;

/** Not transactional, so that every request commits as it does in production. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgresTestConfiguration.class)
class ProjectApiIT {

    private static final String PROJECTS = "/api/v1/projects";
    private static final String EMOJI = "😀";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JsonMapper jsonMapper;

    @Autowired
    private JdbcTemplate jdbc;

    /** Other test classes can share this database. */
    @AfterEach
    void deleteProjects() {
        jdbc.update("delete from project");
    }

    @Test
    @DisplayName("AC-001-02: the list is empty at first, then shows every project, newest first")
    void listsProjectsNewestFirst() throws Exception {
        list().andExpect(content().json("[]"));

        create("First", "One").andExpect(status().isCreated());
        create("Second", null).andExpect(status().isCreated());
        create("Third", "Three").andExpect(status().isCreated());

        list().andExpect(jsonPath("$[*].name").value(contains("Third", "Second", "First")))
                .andExpect(jsonPath("$[*].description").value(contains("Three", null, "One")));
    }

    @Test
    @DisplayName("AC-001-03: creating with a description gives 201, the project and its location")
    void createsWithDescription() throws Exception {
        Instant before = Instant.now().minusMillis(1);

        String body = create("  Website ", "First line\nsecond line")
                .andExpect(status().isCreated())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.length()").value(4))
                .andExpect(jsonPath("$.name").value("Website"))
                .andExpect(jsonPath("$.description").value("First line\nsecond line"))
                .andExpect(result -> {
                    Number id = JsonPath.read(result.getResponse().getContentAsString(), "$.id");
                    header().string("Location", PROJECTS + "/" + id).match(result);
                })
                .andReturn().getResponse().getContentAsString();

        assertThat(Instant.parse(JsonPath.read(body, "$.createdAt"))).isBetween(before, Instant.now());
    }

    @Test
    @DisplayName("AC-001-04: creating without a description gives 201 and a null description")
    void createsWithoutDescription() throws Exception {
        mockMvc.perform(post(PROJECTS).contentType(MediaType.APPLICATION_JSON).content("""
                        {"name": "Website"}"""))
                .andExpect(status().isCreated())
                .andExpect(header().exists("Location"))
                .andExpect(jsonPath("$.name").value("Website"))
                .andExpect(jsonPath("$.description").value(nullValue()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   "})
    @DisplayName("AC-001-05: a blank name gives 400 and creates nothing")
    void rejectsBlankName(String name) throws Exception {
        expectFieldError(create(name, null), 400, "The request is not valid.", "name", "Name is required");

        list().andExpect(jsonPath("$").value(hasSize(0)));
    }

    @Test
    @DisplayName("AC-001-07: a name of 101 characters gives 400 and creates nothing")
    void rejectsLongName() throws Exception {
        expectFieldError(create("a".repeat(101), null),
                400, "The request is not valid.", "name", "Name must be at most 100 characters");

        list().andExpect(jsonPath("$").value(hasSize(0)));
    }

    @Test
    @DisplayName("AC-001-06: names of 1 and 100 characters and a description of 1,000 are saved, also as emoji")
    void acceptsLimits() throws Exception {
        create("a", null).andExpect(status().isCreated());
        create("b".repeat(100), "c".repeat(1000)).andExpect(status().isCreated());
        create(EMOJI.repeat(100), EMOJI.repeat(1000)).andExpect(status().isCreated());

        list().andExpect(jsonPath("$[*].name").value(contains(EMOJI.repeat(100), "b".repeat(100), "a")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"Website", "website", " Website "})
    @DisplayName("AC-001-08: a taken name gives 409 with an error for the name, and creates nothing")
    void rejectsTakenName(String name) throws Exception {
        create("Website", null).andExpect(status().isCreated());

        expectFieldError(create(name, null), 409, "Name is already in use.", "name", "Name is already in use");

        list().andExpect(jsonPath("$").value(hasSize(1)));
    }

    @Test
    @DisplayName("AC-001-09: a description of 1,001 characters gives 400 and creates nothing")
    void rejectsLongDescription() throws Exception {
        expectFieldError(create("Website", "a".repeat(1001)), 400, "The request is not valid.",
                "description", "Description must be at most 1,000 characters");

        list().andExpect(jsonPath("$").value(hasSize(0)));
    }

    @Test
    @DisplayName("AC-001-10: a later request returns the project exactly as it was created")
    void returnsCreatedProjectLater() throws Exception {
        String created = create("Website", "New company site")
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();

        String listed = list().andReturn().getResponse().getContentAsString();

        assertThat(listed).isEqualTo("[" + created + "]");
    }

    @RepeatedTest(5)
    @DisplayName("AC-001-22: of two simultaneous creates with one name, one gives 201 and the other 409")
    void createsOnlyOneOfTwoSimultaneous() throws Exception {
        CyclicBarrier start = new CyclicBarrier(2);
        Callable<Integer> request = () -> {
            start.await(10, TimeUnit.SECONDS);
            return create("Website", null).andReturn().getResponse().getStatus();
        };

        try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
            Future<Integer> first = executor.submit(request);
            Future<Integer> second = executor.submit(request);
            assertThat(List.of(first.get(), second.get())).containsExactlyInAnyOrder(201, 409);
        }

        list().andExpect(jsonPath("$").value(hasSize(1)));
    }

    private ResultActions list() throws Exception {
        return mockMvc.perform(get(PROJECTS)).andExpect(status().isOk());
    }

    private ResultActions create(String name, String description) throws Exception {
        Map<String, String> body = new HashMap<>();
        body.put("name", name);
        body.put("description", description);
        return mockMvc.perform(post(PROJECTS)
                .contentType(MediaType.APPLICATION_JSON)
                .content(jsonMapper.writeValueAsString(body)));
    }

    private static void expectFieldError(
            ResultActions result, int status, String detail, String field, String message) throws Exception {
        result.andExpect(status().is(status))
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(status))
                .andExpect(jsonPath("$.detail").value(detail))
                .andExpect(jsonPath("$.errors").value(contains(Map.of("field", field, "message", message))));
    }
}

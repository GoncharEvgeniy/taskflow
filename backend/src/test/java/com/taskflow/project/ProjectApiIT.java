package com.taskflow.project;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.taskflow.PostgresTestConfiguration;
import com.taskflow.SignedInAsAlice;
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
import java.util.concurrent.locks.LockSupport;
import java.util.stream.Stream;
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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

/** Not transactional, so that every request commits as it does in production. */
@SpringBootTest
@AutoConfigureMockMvc
@Import({PostgresTestConfiguration.class, SignedInAsAlice.class})
class ProjectApiIT {

    private static final String PROJECTS = "/api/v1/projects";
    private static final String EMOJI = "😀";
    private static final long OTHER_OWNER_ID = 1000;
    private static final RequestPostProcessor BOB = jwt().jwt(token -> token.subject("bob"));

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JsonMapper jsonMapper;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PlatformTransactionManager transactionManager;

    /** Other test classes can share this database. */
    @AfterEach
    void deleteProjects() {
        jdbc.update("delete from project");
        jdbc.update("delete from app_user where id <> 1");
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
    @ValueSource(strings = {"", "   ", "\u200B"})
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
        Callable<ResultActions> request = () -> create("Website", null);

        assertThat(statusesOfSimultaneous(request, request)).containsExactlyInAnyOrder(201, 409);

        list().andExpect(jsonPath("$").value(hasSize(1)));
    }

    @Test
    @DisplayName("AC-001-11: renaming keeps the description, creation time and list position")
    void renamesProject() throws Exception {
        createAndGetId("First", "One");
        long id = createAndGetId("Second", "Two");
        createAndGetId("Third", "Three");
        String createdAt = JsonPath.read(listBody(), "$[1].createdAt");

        update(id, "  Renamed ", "Two")
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.length()").value(4))
                .andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.name").value("Renamed"))
                .andExpect(jsonPath("$.description").value("Two"))
                .andExpect(jsonPath("$.createdAt").value(createdAt));

        list().andExpect(jsonPath("$[*].name").value(contains("Third", "Renamed", "First")))
                .andExpect(jsonPath("$[*].description").value(contains("Three", "Two", "One")))
                .andExpect(jsonPath("$[1].createdAt").value(createdAt));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   "})
    @DisplayName("AC-001-12: renaming to a blank name gives 400 and changes nothing")
    void rejectsBlankNameOnUpdate(String name) throws Exception {
        long id = createAndGetId("Website", "New company site");
        String before = listBody();

        expectFieldError(update(id, name, "Changed"), 400, "The request is not valid.", "name", "Name is required");

        assertThat(listBody()).isEqualTo(before);
    }

    @Test
    @DisplayName("AC-001-12: renaming to a name of 101 characters gives 400 and changes nothing")
    void rejectsLongNameOnUpdate() throws Exception {
        long id = createAndGetId("Website", "New company site");
        String before = listBody();

        expectFieldError(update(id, "a".repeat(101), "Changed"),
                400, "The request is not valid.", "name", "Name must be at most 100 characters");

        assertThat(listBody()).isEqualTo(before);
    }

    @Test
    @DisplayName("AC-001-13: renaming to a taken name gives 409 with an error for the name, and changes nothing")
    void rejectsTakenNameOnUpdate() throws Exception {
        createAndGetId("Website", null);
        long id = createAndGetId("Mobile", "Phone app");
        String before = listBody();

        expectFieldError(update(id, "website", "Changed"),
                409, "Name is already in use.", "name", "Name is already in use");

        assertThat(listBody()).isEqualTo(before);
    }

    @RepeatedTest(20)
    @DisplayName("AC-001-13: two projects renamed to each other's names at the same time both give 409")
    void rejectsSimultaneousSwapOfNames() throws Exception {
        long website = createAndGetId("Website", null);
        long mobile = createAndGetId("Mobile", null);
        String before = listBody();

        List<Integer> statuses = statusesOfSimultaneous(
                () -> update(website, "Mobile", null), () -> update(mobile, "Website", null));

        assertThat(statuses).containsExactly(409, 409);
        assertThat(listBody()).isEqualTo(before);
    }

    @Test
    @DisplayName("AC-001-14: a project can change only the case of its own name")
    void changesCaseOfOwnName() throws Exception {
        long id = createAndGetId("website", null);

        update(id, "Website", null).andExpect(status().isOk());

        list().andExpect(jsonPath("$[*].name").value(contains("Website")));
    }

    @Test
    @DisplayName("AC-001-21: updating a deleted project gives 404")
    void reportsDeletedProjectOnUpdate() throws Exception {
        long id = createAndGetId("Website", null);
        jdbc.update("delete from project where id = ?", id);

        expectNotFound(update(id, "Renamed", null));

        list().andExpect(jsonPath("$").value(hasSize(0)));
    }

    @Test
    @DisplayName("AC-001-21: updating another owner's project gives 404 and changes nothing")
    void hidesOtherOwnersProjectOnUpdate() throws Exception {
        jdbc.update("insert into app_user (id, subject) values (?, 'someone-else')", OTHER_OWNER_ID);
        Long id = jdbc.queryForObject(
                "insert into project (owner_id, name, created_at) values (?, 'Website', now()) returning id",
                Long.class, OTHER_OWNER_ID);

        expectNotFound(update(id, "Renamed", null));

        assertThat(jdbc.queryForObject("select name from project where id = ?", String.class, id))
                .isEqualTo("Website");
    }

    @Test
    @DisplayName("AC-001-25: changing only the description keeps the name and list position")
    void changesDescription() throws Exception {
        long id = createAndGetId("First", "One");
        createAndGetId("Second", "Two");

        update(id, "First", "Line one\nline two").andExpect(status().isOk());

        list().andExpect(jsonPath("$[*].name").value(contains("Second", "First")))
                .andExpect(jsonPath("$[*].description").value(contains("Two", "Line one\nline two")));
    }

    @Test
    @DisplayName("AC-001-26: clearing the description saves the project without one")
    void clearsDescription() throws Exception {
        long id = createAndGetId("Website", "New company site");

        update(id, "Website", "")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.description").value(nullValue()));

        list().andExpect(jsonPath("$[0].name").value("Website"))
                .andExpect(jsonPath("$[0].description").value(nullValue()));
    }

    @Test
    @DisplayName("AC-001-27: a description of 1,001 characters gives 400 and changes nothing")
    void rejectsLongDescriptionOnUpdate() throws Exception {
        long id = createAndGetId("Website", "New company site");
        String before = listBody();

        expectFieldError(update(id, "Renamed", "a".repeat(1001)), 400, "The request is not valid.",
                "description", "Description must be at most 1,000 characters");

        assertThat(listBody()).isEqualTo(before);
    }

    @Test
    @DisplayName("AC-001-28: of two saves of one project, both succeed and the second wins")
    void keepsSecondOfTwoSaves() throws Exception {
        long id = createAndGetId("Website", "Original");

        update(id, "First tab", "From the first tab").andExpect(status().isOk());
        update(id, "Second tab", "From the second tab").andExpect(status().isOk());

        list().andExpect(jsonPath("$[*].name").value(contains("Second tab")))
                .andExpect(jsonPath("$[*].description").value(contains("From the second tab")));
    }

    @Test
    @DisplayName("AC-001-17: deleting gives 204 with no body and leaves the other projects unchanged")
    void deletesProject() throws Exception {
        createAndGetId("First", "One");
        String first = listBody();
        long id = createAndGetId("Second", "Two");

        delete(id).andExpect(status().isNoContent()).andExpect(content().string(""));

        assertThat(listBody()).isEqualTo(first);
    }

    @Test
    @DisplayName("AC-001-20: the name of a deleted project can be used again")
    void reusesNameOfDeletedProject() throws Exception {
        long id = createAndGetId("Website", null);
        delete(id).andExpect(status().isNoContent());

        create("Website", null).andExpect(status().isCreated());

        list().andExpect(jsonPath("$[*].name").value(contains("Website")));
    }

    @Test
    @DisplayName("AC-001-21: deleting a project a second time gives 404")
    void reportsDeletedProjectOnDelete() throws Exception {
        long id = createAndGetId("Website", null);
        delete(id).andExpect(status().isNoContent());

        expectNotFound(delete(id));
    }

    @Test
    @DisplayName("AC-001-21: deleting another owner's project gives 404 and keeps it")
    void hidesOtherOwnersProjectOnDelete() throws Exception {
        jdbc.update("insert into app_user (id, subject) values (?, 'someone-else')", OTHER_OWNER_ID);
        Long id = jdbc.queryForObject(
                "insert into project (owner_id, name, created_at) values (?, 'Website', now()) returning id",
                Long.class, OTHER_OWNER_ID);

        expectNotFound(delete(id));

        assertThat(jdbc.queryForObject("select count(*) from project where id = ?", Integer.class, id)).isEqualTo(1);
    }

    @Test
    @DisplayName("AC-004-07: alice and bob each see all of their own projects and none of the other's")
    void listsOnlyOwnProjects() throws Exception {
        create("Website", null).andExpect(status().isCreated());
        createAsBob("Garden").andExpect(status().isCreated());
        create("Mobile", null).andExpect(status().isCreated());
        createAsBob("Kitchen").andExpect(status().isCreated());

        list().andExpect(jsonPath("$[*].name").value(contains("Mobile", "Website")));
        listAsBob().andExpect(jsonPath("$[*].name").value(contains("Kitchen", "Garden")));
    }

    @Test
    @DisplayName("AC-004-08: bob can use the name of one of alice's projects")
    void acceptsNameOfAnotherUsersProject() throws Exception {
        create("Website", null).andExpect(status().isCreated());

        createAsBob("Website").andExpect(status().isCreated());

        listAsBob().andExpect(jsonPath("$[*].name").value(contains("Website")));
    }

    @Test
    @DisplayName("AC-004-09: bob gets the same 404 for alice's project as for none, and it stays unchanged")
    void hidesAnotherUsersProject() throws Exception {
        long alices = createAndGetId("Website", "New company site");
        String before = listBody();
        long missing = alices + 1000;

        String change = "{\"name\": \"Changed\"}";
        assertThat(problemForBob(put(PROJECTS + "/" + alices).content(change), alices))
                .isEqualTo(problemForBob(put(PROJECTS + "/" + missing).content(change), missing));
        assertThat(problemForBob(MockMvcRequestBuilders.delete(PROJECTS + "/" + alices), alices))
                .isEqualTo(problemForBob(MockMvcRequestBuilders.delete(PROJECTS + "/" + missing), missing));

        assertThat(listBody()).isEqualTo(before);
    }

    private ResultActions createAsBob(String name) throws Exception {
        return mockMvc.perform(post(PROJECTS).with(BOB).contentType(MediaType.APPLICATION_JSON)
                .content(jsonMapper.writeValueAsString(Map.of("name", name))));
    }

    private ResultActions listAsBob() throws Exception {
        return mockMvc.perform(get(PROJECTS).with(BOB)).andExpect(status().isOk());
    }

    /** The answer without the id, which is the only part that may differ. */
    private String problemForBob(MockHttpServletRequestBuilder request, long id) throws Exception {
        ResultActions result = mockMvc.perform(request.with(BOB).contentType(MediaType.APPLICATION_JSON));
        expectNotFound(result);
        return result.andReturn().getResponse().getContentAsString().replace(String.valueOf(id), "{id}");
    }

    @Test
    @DisplayName("AC-001-21: updating a project while another request deletes it gives 404")
    void reportsProjectDeletedDuringUpdate() throws Exception {
        long id = createAndGetId("Website", null);

        expectNotFound(whileBeingDeleted(id, () -> update(id, "Renamed", null)));
    }

    @Test
    @DisplayName("AC-001-21: deleting a project while another request deletes it gives 404")
    void reportsProjectDeletedDuringDelete() throws Exception {
        long id = createAndGetId("Website", null);

        expectNotFound(whileBeingDeleted(id, () -> delete(id)));
    }

    @Test
    @DisplayName("T011: half of an emoji gives 400 and creates nothing")
    void rejectsUnpairedSurrogate() throws Exception {
        ResultActions result = mockMvc.perform(post(PROJECTS).contentType(MediaType.APPLICATION_JSON).content("""
                {"name": "\\ud83d"}"""));

        expectFieldError(result, 400, "The request is not valid.", "name", "Contains an unsupported character");
        list().andExpect(jsonPath("$").value(hasSize(0)));
    }

    private static List<Integer> statusesOfSimultaneous(
            Callable<ResultActions> first, Callable<ResultActions> second) throws Exception {
        CyclicBarrier start = new CyclicBarrier(2);
        try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
            List<Future<Integer>> statuses = Stream.of(first, second)
                    .map(request -> executor.submit(() -> {
                        start.await(10, TimeUnit.SECONDS);
                        return request.call().andReturn().getResponse().getStatus();
                    }))
                    .toList();
            return List.of(statuses.get(0).get(), statuses.get(1).get());
        }
    }

    /** Deletes the project, but commits only once the request has found the project and waits for its row. */
    private ResultActions whileBeingDeleted(long id, Callable<ResultActions> request) throws Exception {
        try (ExecutorService executor = Executors.newSingleThreadExecutor()) {
            Future<ResultActions> response = new TransactionTemplate(transactionManager).execute(status -> {
                jdbc.update("delete from project where id = ?", id);
                Future<ResultActions> started = executor.submit(request);
                waitForBlockedRequest();
                return started;
            });
            return response.get(10, TimeUnit.SECONDS);
        }
    }

    private void waitForBlockedRequest() {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (!jdbc.queryForObject("select exists (select from pg_locks where not granted)", Boolean.class)) {
            assertThat(System.nanoTime() - deadline).as("the request should wait for the deleted row").isNegative();
            LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(10));
        }
    }

    private ResultActions list() throws Exception {
        return mockMvc.perform(get(PROJECTS)).andExpect(status().isOk());
    }

    private String listBody() throws Exception {
        return list().andReturn().getResponse().getContentAsString();
    }

    private ResultActions create(String name, String description) throws Exception {
        return mockMvc.perform(post(PROJECTS)
                .contentType(MediaType.APPLICATION_JSON)
                .content(requestBody(name, description)));
    }

    private long createAndGetId(String name, String description) throws Exception {
        String body = create(name, description)
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.<Number>read(body, "$.id").longValue();
    }

    private ResultActions update(long id, String name, String description) throws Exception {
        return mockMvc.perform(put(PROJECTS + "/" + id)
                .contentType(MediaType.APPLICATION_JSON)
                .content(requestBody(name, description)));
    }

    private ResultActions delete(long id) throws Exception {
        return mockMvc.perform(MockMvcRequestBuilders.delete(PROJECTS + "/" + id));
    }

    private String requestBody(String name, String description) {
        Map<String, String> body = new HashMap<>();
        body.put("name", name);
        body.put("description", description);
        return jsonMapper.writeValueAsString(body);
    }

    private static void expectNotFound(ResultActions result) throws Exception {
        result.andExpect(status().isNotFound())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.title").value("Not Found"))
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.detail").value("This project no longer exists."))
                .andExpect(jsonPath("$.errors").doesNotExist());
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

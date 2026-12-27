package com.taskflow;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doThrow;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.anonymous;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.taskflow.user.CurrentUser;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** Compares numbers before and after a call, because the tests share one application and its counters. */
@SpringBootTest
@AutoConfigureMockMvc
@Import({PostgresTestConfiguration.class, SignedInAsAlice.class})
class MetricsIT {

    private static final String PROJECTS = "/api/v1/projects";
    private static final String PROJECT = PROJECTS + "/{id}";
    private static final String REQUESTS = "http_server_requests_seconds_count";
    private static final String REQUEST_BUCKETS = "http_server_requests_seconds_bucket";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbc;

    /** Lets a test make a request fail unexpectedly. */
    @MockitoSpyBean
    private CurrentUser currentUser;

    @AfterEach
    void deleteProjects() {
        jdbc.update("delete from project");
    }

    @Test
    @DisplayName("AC-003-01: the metrics are readable without a login, in the Prometheus text format")
    void publishesMetrics() throws Exception {
        mockMvc.perform(get("/actuator/prometheus").with(anonymous()))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_PLAIN));

        assertThat(metrics()).contains("# TYPE ");
    }

    @Test
    @DisplayName("AC-003-02: requests are counted by method, path and status")
    void countsRequests() throws Exception {
        double listed = sum(REQUESTS, request("GET", PROJECTS, 200));
        double created = sum(REQUESTS, request("POST", PROJECTS, 201));
        double rejected = sum(REQUESTS, request("POST", PROJECTS, 409));

        mockMvc.perform(get(PROJECTS)).andExpect(status().isOk());
        mockMvc.perform(get(PROJECTS)).andExpect(status().isOk());
        create("Website").andExpect(status().isCreated());
        create("Website").andExpect(status().isConflict());

        assertThat(sum(REQUESTS, request("GET", PROJECTS, 200)) - listed).isEqualTo(2);
        assertThat(sum(REQUESTS, request("POST", PROJECTS, 201)) - created).isEqualTo(1);
        assertThat(sum(REQUESTS, request("POST", PROJECTS, 409)) - rejected).isEqualTo(1);
    }

    @Test
    @DisplayName("AC-003-03: an operation shows how many requests finished within each time limit")
    void publishesResponseTimes() throws Exception {
        mockMvc.perform(get(PROJECTS)).andExpect(status().isOk());

        List<String> buckets = samples(REQUEST_BUCKETS, request("GET", PROJECTS, 200)).toList();

        assertThat(buckets).hasSizeGreaterThan(10).anyMatch(line -> line.contains("le=\"+Inf\""));
    }

    @Test
    @DisplayName("AC-003-04: requests for different projects are counted under one path without their ids")
    void groupsProjectsUnderOnePath() throws Exception {
        int first = createdId("First");
        int second = createdId("Second");
        double updated = sum(REQUESTS, request("PUT", PROJECT, 200));

        update(first, "First again").andExpect(status().isOk());
        update(second, "Second again").andExpect(status().isOk());

        assertThat(sum(REQUESTS, request("PUT", PROJECT, 200)) - updated).isEqualTo(2);
        assertThat(metrics()).doesNotContain(PROJECTS + "/" + first, PROJECTS + "/" + second);
    }

    @Test
    @DisplayName("AC-003-05: a request that fails unexpectedly is counted as a server error")
    void countsServerErrors() throws Exception {
        double failed = sum(REQUESTS, request("GET", PROJECTS, 500));
        doThrow(new IllegalStateException("unexpected")).when(currentUser).id();

        mockMvc.perform(get(PROJECTS)).andExpect(status().isInternalServerError());

        assertThat(sum(REQUESTS, request("GET", PROJECTS, 500)) - failed).isEqualTo(1);
    }

    @Test
    @DisplayName("AC-003-02: a request without a valid login is counted by method and status, under no path")
    void countsRequestsWithoutLogin() throws Exception {
        double refused = sum(REQUESTS, request("GET", "UNKNOWN", 401));

        mockMvc.perform(get(PROJECTS).with(anonymous())).andExpect(status().isUnauthorized());

        assertThat(sum(REQUESTS, request("GET", "UNKNOWN", 401)) - refused).isEqualTo(1);
    }

    @Test
    @DisplayName("AC-003-06: creating a project raises the number of projects created by one")
    void countsCreatedProject() throws Exception {
        double before = creations();

        create("Website").andExpect(status().isCreated());

        assertThat(creations() - before).isEqualTo(1);
    }

    @Test
    @DisplayName("AC-003-07: a create that is rejected or fails does not change the number of projects created")
    void ignoresFailedCreates() throws Exception {
        create("Website").andExpect(status().isCreated());
        double before = creations();

        create("Website").andExpect(status().isConflict());
        create("").andExpect(status().isBadRequest());
        doThrow(new IllegalStateException("unexpected")).when(currentUser).id();
        create("Mobile").andExpect(status().isInternalServerError());

        assertThat(creations()).isEqualTo(before);
    }

    @Test
    @DisplayName("AC-003-08: editing or deleting a project does not change the number of projects created")
    void ignoresEditsAndDeletes() throws Exception {
        int id = createdId("Website");
        double before = creations();

        update(id, "Web shop").andExpect(status().isOk());
        mockMvc.perform(delete(PROJECT, id)).andExpect(status().isNoContent());

        assertThat(creations()).isEqualTo(before);
    }

    @Test
    @DisplayName("AC-003-10: memory, garbage collection, threads and uptime are published")
    void publishesJvmMetrics() throws Exception {
        assertThat(sum("jvm_memory_used_bytes")).isPositive();
        assertThat(samples("jvm_gc_memory_allocated_bytes_total")).isNotEmpty();
        assertThat(sum("jvm_threads_live_threads")).isPositive();
        assertThat(sum("process_uptime_seconds")).isPositive();
    }

    @Test
    @DisplayName("AC-003-11: every metric carries the application label")
    void labelsEveryMetric() throws Exception {
        List<String> samples = metrics().lines().filter(line -> !line.startsWith("#")).toList();

        assertThat(samples).isNotEmpty().allMatch(line -> line.contains("application=\"taskflow-backend\""));
    }

    @Test
    @DisplayName("AC-003-12: a project's name and description do not appear in the metrics")
    void hidesProjectTexts() throws Exception {
        create("Zebra crossing", "Painted yesterday").andExpect(status().isCreated());

        assertThat(metrics()).contains(REQUESTS).doesNotContain("Zebra", "Painted");
    }

    @ParameterizedTest
    @ValueSource(strings = {"beans", "configprops", "env", "heapdump", "info", "loggers", "metrics"})
    @DisplayName("AC-003-13: other internal information is not available")
    void hidesOtherEndpoints(String endpoint) throws Exception {
        mockMvc.perform(get("/actuator/{endpoint}", endpoint)).andExpect(status().isNotFound());
    }

    private double creations() throws Exception {
        String metric = "taskflow_project_creations_total";
        // A sum would be 0 without the metric, and hide that it is missing.
        assertThat(samples(metric)).hasSize(1);
        return sum(metric);
    }

    private int createdId(String name) throws Exception {
        String body = create(name)
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return JsonPath.read(body, "$.id");
    }

    private ResultActions create(String name) throws Exception {
        return create(name, "");
    }

    private ResultActions create(String name, String description) throws Exception {
        return mockMvc.perform(
                post(PROJECTS).contentType(MediaType.APPLICATION_JSON).content(json(name, description)));
    }

    private ResultActions update(int id, String name) throws Exception {
        return mockMvc.perform(
                put(PROJECT, id).contentType(MediaType.APPLICATION_JSON).content(json(name, "")));
    }

    private static String json(String name, String description) {
        return "{\"name\": \"%s\", \"description\": \"%s\"}".formatted(name, description);
    }

    private String metrics() throws Exception {
        return mockMvc.perform(get("/actuator/prometheus").with(anonymous()))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
    }

    /** The lines of a metric that have all the given labels. */
    private Stream<String> samples(String metric, String... labels) throws Exception {
        return metrics()
                .lines()
                .filter(line -> line.startsWith(metric + "{") && Stream.of(labels).allMatch(line::contains));
    }

    private double sum(String metric, String... labels) throws Exception {
        return samples(metric, labels)
                .mapToDouble(line -> Double.parseDouble(line.substring(line.lastIndexOf(' ') + 1)))
                .sum();
    }

    private static String[] request(String method, String path, int status) {
        return new String[] {"method=\"" + method + "\"", "uri=\"" + path + "\"", "status=\"" + status + "\""};
    }
}

package com.taskflow;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.anonymous;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;
import org.yaml.snakeyaml.Yaml;
import tools.jackson.databind.json.JsonMapper;

/** Compares the generated OpenAPI document with the design contract. Wording and examples may differ. */
@SpringBootTest
@AutoConfigureMockMvc
@Import({PostgresTestConfiguration.class, SignedInAsAlice.class})
class OpenApiIT {

    private static final Path CONTRACT = Path.of("../specs/001-projects/contracts/projects-api.yaml");
    private static final String BASE_PATH = "/api/v1";
    private static final Set<String> METHODS =
            Set.of("get", "put", "post", "delete", "options", "head", "patch", "trace");
    private static final Set<String> WORDING = Set.of("summary", "description", "example", "examples");

    /**
     * springdoc copies this from the rule for characters that cannot be stored, which the contract leaves out. A JSON
     * Schema pattern may match any part of the text, so this one accepts everything and both documents mean the same.
     */
    private static final String STORABLE_PATTERN = "[^\\x00\\p{Cs}]*";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JsonMapper jsonMapper;

    private Map<String, Map<String, Object>> expected;
    private Map<String, Map<String, Object>> actual;

    @BeforeEach
    void readDocuments() throws Exception {
        try (Reader reader = Files.newBufferedReader(CONTRACT)) {
            expected = operations(new Yaml().load(reader), BASE_PATH);
        }
        String json = mockMvc.perform(get("/v3/api-docs").with(anonymous()))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        actual = operations(map(jsonMapper.readValue(json, Map.class)), "");
    }

    @Test
    @DisplayName("T041: the document has exactly the four operations in the contract")
    void hasTheContractOperations() {
        assertThat(expected).hasSize(4);
        assertThat(operationIds(actual)).isEqualTo(operationIds(expected));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "get /api/v1/projects", "post /api/v1/projects", "put /api/v1/projects/{id}", "delete /api/v1/projects/{id}"
    })
    @DisplayName("T041: an operation has the same status codes as the contract")
    void hasTheContractStatusCodes(String operation) {
        assertThat(map(actual.get(operation).get("responses")).keySet())
                .isEqualTo(map(expected.get(operation).get("responses")).keySet());
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "get /api/v1/projects", "post /api/v1/projects", "put /api/v1/projects/{id}", "delete /api/v1/projects/{id}"
    })
    @DisplayName("T041: an operation has the same parameters and request schema as the contract")
    void hasTheContractRequest(String operation) {
        assertThat(actual.get(operation).get("parameters")).isEqualTo(expected.get(operation).get("parameters"));
        assertThat(actual.get(operation).get("requestBody")).isEqualTo(expected.get(operation).get("requestBody"));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "get /api/v1/projects", "post /api/v1/projects", "put /api/v1/projects/{id}", "delete /api/v1/projects/{id}"
    })
    @DisplayName("T041: an operation has the same response and problem schemas as the contract")
    void hasTheContractResponses(String operation) {
        assertThat(actual.get(operation).get("responses")).isEqualTo(expected.get(operation).get("responses"));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "get /api/v1/projects", "post /api/v1/projects", "put /api/v1/projects/{id}", "delete /api/v1/projects/{id}"
    })
    @DisplayName("AC-004-10: an operation needs the same login as in the contract")
    void hasTheContractLogin(String operation) {
        assertThat(expected.get(operation).get("security")).isNotEqualTo(Set.of());
        assertThat(actual.get(operation).get("security")).isEqualTo(expected.get(operation).get("security"));
    }

    /** CI turns this file into frontend/src/api/types.ts and fails if the committed file differs. */
    @Test
    @DisplayName("writes the document to target/openapi.json for the frontend type check")
    void writesTheDocumentForTheFrontend() throws Exception {
        String json = mockMvc.perform(get("/v3/api-docs").with(anonymous()))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        Path file = Path.of("target/openapi.json");
        Files.writeString(file, json);
        assertThat(file).isNotEmptyFile();
    }

    /** Every operation by method and path, with references resolved and wording removed. */
    private static Map<String, Map<String, Object>> operations(Map<String, Object> document, String basePath) {
        Map<String, Map<String, Object>> operations = new TreeMap<>();
        map(document.get("paths")).forEach((path, item) -> map(item).forEach((method, value) -> {
            if (METHODS.contains(method)) {
                Map<String, Object> operation = map(normalize(document, value));
                // A path can declare parameters for all its operations.
                List<Object> parameters = new ArrayList<>(list(map(item).get("parameters")));
                parameters.addAll(list(map(value).get("parameters")));
                operation.put("parameters", normalize(document, parameters));
                operation.put("security", logins(document, map(value)));
                operations.put(method + " " + basePath + path, operation);
            }
        }));
        return operations;
    }

    /** The ways to log in that an operation accepts, without the names the document gives them. */
    private static Set<Object> logins(Map<String, Object> document, Map<String, Object> operation) {
        // An operation without its own rule follows the document's.
        Object rules = operation.getOrDefault("security", document.get("security"));
        Set<Object> logins = new HashSet<>();
        list(rules).forEach(rule -> map(rule).keySet().forEach(name ->
                logins.add(normalize(document, resolve(document, "#/components/securitySchemes/" + name)))));
        return logins;
    }

    private static Object normalize(Map<String, Object> document, Object node) {
        if (node instanceof List<?> items) {
            // The order of required fields, types and parameters has no meaning.
            Set<Object> normalized = new HashSet<>();
            items.forEach(item -> normalized.add(normalize(document, item)));
            return normalized;
        }
        if (!(node instanceof Map<?, ?>)) {
            return node;
        }
        Map<String, Object> source = map(node);
        if (source.get("$ref") instanceof String reference) {
            return normalize(document, resolve(document, reference));
        }
        Map<String, Object> normalized = new TreeMap<>();
        source.forEach((key, value) -> {
            if (key.equals("properties")) {
                // These keys are field names, so "description" is a field here and not wording.
                Map<String, Object> fields = new TreeMap<>();
                map(value).forEach((field, schema) -> fields.put(field, normalize(document, schema)));
                normalized.put(key, fields);
            } else if (!WORDING.contains(key) && !hasNoEffect(key, value)) {
                normalized.put(key, normalize(document, value));
            }
        });
        return normalized;
    }

    private static boolean hasNoEffect(String key, Object value) {
        // "simple" is the only style OpenAPI allows for a header, and the default when it is left out.
        return (key.equals("pattern") && STORABLE_PATTERN.equals(value))
                || (key.equals("style") && "simple".equals(value));
    }

    private static Object resolve(Map<String, Object> document, String reference) {
        assertThat(reference).startsWith("#/");
        Object target = document;
        for (String key : reference.substring(2).split("/")) {
            target = map(target).get(key);
        }
        assertThat(target).as(reference).isNotNull();
        return target;
    }

    private static Map<String, Object> operationIds(Map<String, Map<String, Object>> operations) {
        Map<String, Object> ids = new TreeMap<>();
        operations.forEach((operation, value) -> ids.put(operation, value.get("operationId")));
        return ids;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> map(Object node) {
        return (Map<String, Object>) node;
    }

    private static List<?> list(Object node) {
        return node == null ? List.of() : (List<?>) node;
    }
}

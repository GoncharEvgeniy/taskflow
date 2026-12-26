package com.taskflow.common;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotBlank;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.AuthenticationServiceException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@ExtendWith(OutputCaptureExtension.class)
class ApiExceptionHandlerTest {

    private static final String INTERNAL_DETAIL = "password=hunter2";

    private final MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new TestController())
            .setControllerAdvice(new ApiExceptionHandler())
            .build();

    @Test
    @DisplayName("T007: invalid fields give 400 with every field and its message in the errors list")
    void reportsInvalidFields() throws Exception {
        mockMvc.perform(post("/test").contentType(MediaType.APPLICATION_JSON).content("""
                        {"name": " ", "size": 11}"""))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.title").value("Bad Request"))
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.detail").value("The request is not valid."))
                .andExpect(jsonPath("$.errors").value(containsInAnyOrder(
                        Map.of("field", "name", "message", "Name is required"),
                        Map.of("field", "size", "message", "Size must be at most 10"))));
    }

    @Test
    @DisplayName("T007: malformed JSON gives 400 without an errors list")
    void reportsMalformedJson() throws Exception {
        mockMvc.perform(post("/test").contentType(MediaType.APPLICATION_JSON).content("{\"name\": "))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.title").value("Bad Request"))
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.detail").isNotEmpty())
                .andExpect(jsonPath("$.errors").doesNotExist());
    }

    @Test
    @DisplayName("T007: a non-numeric id gives 400 without an errors list")
    void reportsNonNumericId() throws Exception {
        mockMvc.perform(get("/test/abc"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.title").value("Bad Request"))
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.detail").isNotEmpty())
                .andExpect(jsonPath("$.errors").doesNotExist());
    }

    @Test
    @DisplayName("AC-001-24: an unexpected exception gives 500 with no internal details, and is logged")
    void hidesAndLogsUnexpectedException(CapturedOutput output) throws Exception {
        mockMvc.perform(get("/test/1"))
                .andExpect(status().isInternalServerError())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.title").value("Internal Server Error"))
                .andExpect(jsonPath("$.status").value(500))
                .andExpect(jsonPath("$.detail").value("Something went wrong. Please try again."))
                .andExpect(content().string(not(containsString(INTERNAL_DETAIL))))
                .andExpect(content().string(not(containsString("IllegalStateException"))));

        assertThat(output).contains("ERROR", "IllegalStateException", INTERNAL_DETAIL);
    }

    @Test
    @DisplayName("AC-001-24: a server error raised by Spring itself is also hidden and logged")
    void hidesAndLogsSpringServerError(CapturedOutput output) throws Exception {
        mockMvc.perform(get("/test/misconfigured"))
                .andExpect(status().isInternalServerError())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value("Something went wrong. Please try again."))
                .andExpect(content().string(not(containsString("missingVariable"))));

        assertThat(output).contains("ERROR", "MissingPathVariableException");
    }

    @Test
    @DisplayName("AC-004-10: an authentication error gives 401, asks to sign in again and hides the reason")
    void reportsAuthenticationError() throws Exception {
        mockMvc.perform(get("/test/signed-out"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.title").value("Unauthorized"))
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.detail").value("Please sign in again."))
                .andExpect(content().string(not(containsString(INTERNAL_DETAIL))));
    }

    @Test
    @DisplayName("AC-004-22: an authentication that could not be checked is a server error, hidden and logged")
    void reportsUncheckableAuthentication(CapturedOutput output) throws Exception {
        mockMvc.perform(get("/test/login-server-down"))
                .andExpect(status().isInternalServerError())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(500))
                .andExpect(jsonPath("$.detail").value("Something went wrong. Please try again."));

        assertThat(output).contains("ERROR", "AuthenticationServiceException", INTERNAL_DETAIL);
    }

    record TestRequest(
            @NotBlank(message = "Name is required") String name,
            @Max(value = 10, message = "Size must be at most 10") int size) {}

    @RestController
    static class TestController {

        @PostMapping("/test")
        void create(@Valid @RequestBody TestRequest request) {}

        @GetMapping("/test/{id}")
        void fail(@PathVariable("id") long id) {
            throw new IllegalStateException(INTERNAL_DETAIL);
        }

        /** The path has no such variable, so Spring raises a 500 before calling this. */
        @GetMapping("/test/misconfigured")
        void misconfigured(@PathVariable("missingVariable") String value) {}

        @GetMapping("/test/signed-out")
        void signedOut() {
            throw new BadCredentialsException(INTERNAL_DETAIL);
        }

        @GetMapping("/test/login-server-down")
        void loginServerDown() {
            throw new AuthenticationServiceException(INTERNAL_DETAIL);
        }
    }
}

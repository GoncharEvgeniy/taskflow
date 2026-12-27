package com.taskflow;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.MockMvcBuilderCustomizer;
import org.springframework.context.annotation.Bean;

/**
 * Sends every MockMvc request as alice, unless the request names another user or {@code anonymous()}. Use with
 * {@code @Import}.
 */
@TestConfiguration(proxyBeanMethods = false)
public class SignedInAsAlice {

    /** alice's permanent id in the realm file. */
    public static final String SUBJECT = "0b6f3c1e-5d0a-4a57-9d1c-6a1f3f0c0a01";

    @Bean
    MockMvcBuilderCustomizer signInAsAlice() {
        return mockMvc -> mockMvc.defaultRequest(get("/").with(jwt().jwt(token -> token.subject(SUBJECT))));
    }
}

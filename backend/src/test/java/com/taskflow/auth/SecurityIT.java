package com.taskflow.auth;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpServer;
import com.taskflow.PostgresTestConfiguration;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** Sends real tokens over HTTP, because MockMvc puts the user in place without checking a token. */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@Import(PostgresTestConfiguration.class)
class SecurityIT {

    private static final String PROJECTS = "/api/v1/projects";
    private static final String ISSUER = "http://login.test/realms/taskflow";
    private static final long PROJECT_ID = 1000;

    private static final RSAKey KEY = newKey("published");
    private static final RSAKey UNKNOWN_KEY = newKey("unknown");
    private static final HttpServer LOGIN_SERVER = startLoginServer();
    private static volatile boolean loginServerWorks = true;

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbc;

    enum Operation {
        LIST("GET", PROJECTS, null),
        CREATE("POST", PROJECTS, "{\"name\": \"Changed\"}"),
        UPDATE("PUT", PROJECTS + "/" + PROJECT_ID, "{\"name\": \"Changed\"}"),
        DELETE("DELETE", PROJECTS + "/" + PROJECT_ID, null);

        private final String method;
        private final String path;
        private final String body;

        Operation(String method, String path, String body) {
            this.method = method;
            this.path = path;
            this.body = body;
        }
    }

    @DynamicPropertySource
    static void useTestLoginServer(DynamicPropertyRegistry registry) {
        registry.add("OIDC_ISSUER", () -> ISSUER);
        registry.add("OIDC_JWKS", () -> "http://127.0.0.1:" + LOGIN_SERVER.getAddress().getPort() + "/certs");
    }

    @AfterAll
    static void stopLoginServer() {
        LOGIN_SERVER.stop(0);
    }

    @BeforeEach
    void addProject() {
        jdbc.update(
                "insert into project (id, owner_id, name, created_at) values (?, 1, 'Website', now())", PROJECT_ID);
    }

    @AfterEach
    void reset() {
        jdbc.update("delete from project");
        loginServerWorks = true;
    }

    @ParameterizedTest
    @EnumSource
    @DisplayName("AC-004-10: a call without a token gives 401 in the problem format and changes nothing")
    void refusesMissingToken(Operation operation) throws Exception {
        assertUnauthorized(call(operation, null));
    }

    @ParameterizedTest
    @EnumSource
    @DisplayName("AC-004-11: a call with an expired token gives 401 in the problem format and changes nothing")
    void refusesExpiredToken(Operation operation) throws Exception {
        // Two minutes, because clocks may differ by one.
        assertUnauthorized(call(operation, token(KEY, ISSUER, Instant.now().minusSeconds(120))));
    }

    @ParameterizedTest
    @EnumSource
    @DisplayName("AC-004-11: a call with an altered token gives 401 in the problem format and changes nothing")
    void refusesAlteredToken(Operation operation) throws Exception {
        String[] valid = validToken().split("\\.");
        String otherUser = claims(ISSUER, Instant.now().plusSeconds(300)).subject("someone-else").build()
                .toPayload().toBase64URL().toString();

        assertUnauthorized(call(operation, valid[0] + "." + otherUser + "." + valid[2]));
    }

    @ParameterizedTest
    @EnumSource
    @DisplayName("AC-004-11: a call with another login server's token gives 401 in the problem format "
            + "and changes nothing")
    void refusesTokenFromAnotherLoginServer(Operation operation) throws Exception {
        Instant later = Instant.now().plusSeconds(300);

        assertUnauthorized(call(operation, token(KEY, "http://other.test/realms/taskflow", later)));
        assertUnauthorized(call(operation, token(UNKNOWN_KEY, ISSUER, later)));
    }

    @ParameterizedTest
    @EnumSource
    @DisplayName("AC-004-07: a call with a token that names no user gives 401 in the problem format "
            + "and changes nothing")
    void refusesTokenWithoutUser(Operation operation) throws Exception {
        JWTClaimsSet.Builder claims = claims(ISSUER, Instant.now().plusSeconds(300));

        assertUnauthorized(call(operation, sign(KEY, claims.subject(null))));
        assertUnauthorized(call(operation, sign(KEY, claims.subject(" "))));
    }

    @ParameterizedTest
    @EnumSource
    @DisplayName("AC-004-11: a call with a token for another app gives 401 in the problem format and changes nothing")
    void refusesTokenForAnotherApp(Operation operation) throws Exception {
        JWTClaimsSet.Builder claims = claims(ISSUER, Instant.now().plusSeconds(300));

        assertUnauthorized(call(operation, sign(KEY, claims.audience("another-app"))));
        assertUnauthorized(call(operation, sign(KEY, claims.audience((String) null))));
    }

    @Test
    @DisplayName("AC-004-11: a call with a valid token is accepted")
    void acceptsValidToken() throws Exception {
        HttpResponse<String> response = call(Operation.LIST, validToken());

        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        assertThat(response.headers().firstValue("Set-Cookie")).isEmpty();
    }

    @Test
    @DisplayName("AC-004-22: a token that cannot be checked gives 500 in the problem format, not 401")
    void reportsUncheckableToken() throws Exception {
        loginServerWorks = false;

        // The backend remembers the keys it has seen, so only an unknown one makes it ask the login server.
        HttpResponse<String> response =
                call(Operation.LIST, token(UNKNOWN_KEY, ISSUER, Instant.now().plusSeconds(300)));

        assertProblem(response, 500, "Something went wrong. Please try again.");
        assertThat(response.headers().firstValue("WWW-Authenticate")).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "/actuator/health", "/actuator/health/liveness", "/actuator/health/readiness", "/actuator/prometheus"
    })
    @DisplayName("AC-004-23: the health checks and the metrics need no token")
    void leavesMonitoringOpen(String path) throws Exception {
        assertThat(get(path).statusCode()).isEqualTo(200);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/v3/api-docs", "/swagger-ui/index.html"})
    @DisplayName("the API documentation needs no token")
    void leavesDocumentationOpen(String path) throws Exception {
        assertThat(get(path).statusCode()).isEqualTo(200);
    }

    @Test
    @DisplayName("an address that Spring rejects gives 400 and not 401")
    void keepsTheStatusOfRejectedAddress() throws Exception {
        assertThat(get("//projects").statusCode()).isEqualTo(400);
    }

    private void assertUnauthorized(HttpResponse<String> response) {
        assertProblem(response, 401, "Please sign in again.");
        assertThat(response.headers().firstValue("WWW-Authenticate"))
                // The backend's own address means nothing to a caller.
                .hasValueSatisfying(value -> assertThat(value).startsWith("Bearer").doesNotContain("http"));
        assertThat(jdbc.queryForList("select id, name from project"))
                .isEqualTo(List.of(Map.of("id", PROJECT_ID, "name", "Website")));
    }

    private static void assertProblem(HttpResponse<String> response, int status, String detail) {
        assertThat(response.statusCode()).as(response.body()).isEqualTo(status);
        assertThat(response.headers().firstValue("Content-Type")).hasValue("application/problem+json");
        assertThat(JsonPath.<Integer>read(response.body(), "$.status")).isEqualTo(status);
        assertThat(JsonPath.<String>read(response.body(), "$.detail")).isEqualTo(detail);
        assertThat(response.headers().firstValue("Set-Cookie")).isEmpty();
    }

    private HttpResponse<String> call(Operation operation, String token) throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(uri(operation.path))
                .header("Content-Type", "application/json")
                .method(operation.method, operation.body == null
                        ? BodyPublishers.noBody()
                        : BodyPublishers.ofString(operation.body));
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        return send(request);
    }

    private HttpResponse<String> get(String path) throws Exception {
        return send(HttpRequest.newBuilder(uri(path)));
    }

    private static HttpResponse<String> send(HttpRequest.Builder request) throws Exception {
        try (HttpClient http = HttpClient.newHttpClient()) {
            return http.send(request.build(), BodyHandlers.ofString());
        }
    }

    private URI uri(String path) {
        return URI.create("http://127.0.0.1:" + port + path);
    }

    private static String validToken() throws JOSEException {
        return token(KEY, ISSUER, Instant.now().plusSeconds(300));
    }

    private static String token(RSAKey key, String issuer, Instant expiry) throws JOSEException {
        return sign(key, claims(issuer, expiry));
    }

    private static String sign(RSAKey key, JWTClaimsSet.Builder claims) throws JOSEException {
        SignedJWT jwt = new SignedJWT(
                new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(key.getKeyID()).build(), claims.build());
        jwt.sign(new RSASSASigner(key));
        return jwt.serialize();
    }

    private static JWTClaimsSet.Builder claims(String issuer, Instant expiry) {
        return new JWTClaimsSet.Builder()
                .subject("someone")
                .issuer(issuer)
                .audience("taskflow-api")
                .expirationTime(Date.from(expiry));
    }

    private static RSAKey newKey(String id) {
        try {
            return new RSAKeyGenerator(2048).keyID(id).generate();
        } catch (JOSEException e) {
            throw new IllegalStateException(e);
        }
    }

    private static HttpServer startLoginServer() {
        try {
            byte[] keys = new JWKSet(KEY.toPublicJWK()).toString().getBytes(UTF_8);
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/certs", exchange -> {
                try (exchange) {
                    if (loginServerWorks) {
                        exchange.getResponseHeaders().add("Content-Type", "application/json");
                        exchange.sendResponseHeaders(200, keys.length);
                        exchange.getResponseBody().write(keys);
                    } else {
                        exchange.sendResponseHeaders(503, -1);
                    }
                }
            });
            server.start();
            return server;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}

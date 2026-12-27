package com.taskflow.auth;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import com.taskflow.PostgresTestConfiguration;
import java.net.URI;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.UnaryOperator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.MountableFile;

/** Checks the realm file that Compose and Kubernetes use, with a real Keycloak. Other tests make their own tokens. */
@Testcontainers
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@Import(PostgresTestConfiguration.class)
class KeycloakIT {

    private static final Path REALM_FILE = Path.of("../deploy/k8s/base/keycloak/taskflow-realm.json");
    private static final String PASSWORD = UUID.randomUUID().toString();
    private static final String APP = "http://localhost:3000";

    @Container
    private static final GenericContainer<?> KEYCLOAK = new GenericContainer<>("quay.io/keycloak/keycloak:26.8")
            .withCommand("start-dev", "--import-realm")
            .withEnv("TEST_USER_PASSWORD", PASSWORD)
            .withCopyFileToContainer(
                    MountableFile.forHostPath(REALM_FILE), "/opt/keycloak/data/import/taskflow-realm.json")
            .withExposedPorts(8080)
            .waitingFor(Wait.forHttp("/realms/taskflow/.well-known/openid-configuration")
                    .forPort(8080)
                    .withStartupTimeout(Duration.ofMinutes(2)));

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbc;

    @DynamicPropertySource
    static void useKeycloak(DynamicPropertyRegistry registry) {
        registry.add("OIDC_ISSUER", KeycloakIT::issuer);
        registry.add("OIDC_JWKS", () -> issuer() + "/protocol/openid-connect/certs");
    }

    @AfterEach
    void deleteProjects() {
        jdbc.update("delete from project");
    }

    @ParameterizedTest
    @CsvSource({"alice, 0b6f3c1e-5d0a-4a57-9d1c-6a1f3f0c0a01", "bob, 0b6f3c1e-5d0a-4a57-9d1c-6a1f3f0c0b02"})
    @DisplayName("AC-004-02, AC-004-03, AC-004-26: a test user signs in with only a username and password, "
            + "and the tokens carry their fixed id and username")
    void signsIn(String username, String id) throws Exception {
        Tokens tokens = new Browser().signIn(username);

        assertThat(claims(tokens.access())).containsEntry("iss", issuer()).containsEntry("sub", id);
        assertThat(claims(tokens.id())).containsEntry("sub", id).containsEntry("preferred_username", username);
    }

    @Test
    @DisplayName("Keycloak has no warning about our client, such as a deprecated setting in the realm file")
    void hasNoWarningAboutClient() throws Exception {
        new Browser().signIn("alice");

        assertThat(KEYCLOAK.getLogs().lines().filter(line -> line.contains("WARN")))
                .noneMatch(line -> line.contains("taskflow-frontend"));
    }

    @Test
    @DisplayName("AC-004-24, AC-004-28: after Keycloak was set up from the realm file, alice has the older projects")
    void keepsProjectsOfAlice() throws Exception {
        jdbc.update("insert into project (owner_id, name, created_at) values (1, 'Website', now())");

        HttpResponse<String> projects = listProjects(new Browser().signIn("alice").access());

        assertThat(projects.statusCode()).as(projects.body()).isEqualTo(200);
        assertThat(JsonPath.<List<String>>read(projects.body(), "$[*].name")).containsExactly("Website");
    }

    @Test
    @DisplayName("AC-004-04, AC-004-28: bob can use TaskFlow after the first sign-in and starts without projects")
    void startsEmptyForBob() throws Exception {
        jdbc.update("insert into project (owner_id, name, created_at) values (1, 'Website', now())");

        HttpResponse<String> projects = listProjects(new Browser().signIn("bob").access());

        assertThat(projects.statusCode()).as(projects.body()).isEqualTo(200);
        assertThat(projects.body()).isEqualTo("[]");
    }

    @Test
    @DisplayName("AC-004-12: a project that alice creates is there after signing in from another browser")
    void showsProjectsInAnotherBrowser() throws Exception {
        HttpResponse<String> created = callApi(new Browser().signIn("alice").access(), request -> request
                .header("Content-Type", "application/json")
                .POST(BodyPublishers.ofString("{\"name\": \"Website\"}")));
        assertThat(created.statusCode()).as(created.body()).isEqualTo(201);

        HttpResponse<String> projects = listProjects(new Browser().signIn("alice").access());

        assertThat(JsonPath.<List<String>>read(projects.body(), "$[*].name")).containsExactly("Website");
    }

    @Test
    @DisplayName("AC-004-07, AC-004-11: a token that alice gets for one of Keycloak's own clients is refused")
    void refusesTokenOfAnotherClient() throws Exception {
        HttpResponse<String> answer;
        // Not with the browser below, because this client allows no web page to ask for tokens.
        try (HttpClient http = HttpClient.newHttpClient()) {
            answer = http.send(
                    HttpRequest.newBuilder(URI.create(issuer() + "/protocol/openid-connect/token"))
                            .header("Content-Type", "application/x-www-form-urlencoded")
                            .POST(BodyPublishers.ofString(Browser.form(Map.of(
                                    "grant_type", "password",
                                    "client_id", "admin-cli",
                                    "username", "alice",
                                    "password", PASSWORD))))
                            .build(),
                    BodyHandlers.ofString());
        }
        assertThat(answer.statusCode()).as(answer.body()).isEqualTo(200);

        HttpResponse<String> projects = listProjects(JsonPath.read(answer.body(), "$.access_token"));

        assertThat(projects.statusCode()).as(projects.body()).isEqualTo(401);
    }

    @Test
    @DisplayName("AC-004-06: a renewed login belongs to the same user and session, which the frontend checks")
    void renewsLogin() throws Exception {
        Browser browser = new Browser();
        Tokens tokens = browser.signIn("alice");

        HttpResponse<String> renewed = browser.token(Map.of(
                "grant_type", "refresh_token",
                "client_id", "taskflow-frontend",
                "refresh_token", tokens.refresh()));

        assertThat(renewed.statusCode()).as(renewed.body()).isEqualTo(200);
        assertThat(claims(tokens.id())).containsKeys("sub", "sid");
        assertThat(claims(JsonPath.read(renewed.body(), "$.id_token")))
                .containsEntry("sub", claims(tokens.id()).get("sub"))
                .containsEntry("sid", claims(tokens.id()).get("sid"));
        assertThat(listProjects(JsonPath.read(renewed.body(), "$.access_token")).statusCode()).isEqualTo(200);
    }

    @Test
    @DisplayName("AC-004-13, AC-004-14: signing out leads back to the app, ends the session, "
            + "and the next sign-in asks for username and password")
    void signsOut() throws Exception {
        Browser browser = new Browser();
        Tokens tokens = browser.signIn("alice");
        // Until then, the login server recognises the browser and does not ask.
        assertThat(browser.openLoginPage("unused").statusCode()).isEqualTo(302);

        HttpResponse<String> signedOut = browser.get("/protocol/openid-connect/logout?" + Browser.form(Map.of(
                "client_id", "taskflow-frontend",
                "id_token_hint", tokens.id(),
                "post_logout_redirect_uri", APP + "/")));

        assertThat(signedOut.statusCode()).as(signedOut.body()).isEqualTo(302);
        assertThat(signedOut.headers().firstValue("Location")).hasValue(APP + "/");
        assertThat(browser.token(Map.of(
                        "grant_type", "refresh_token",
                        "client_id", "taskflow-frontend",
                        "refresh_token", tokens.refresh())).body())
                .contains("invalid_grant");
        HttpResponse<String> loginPage = browser.openLoginPage("unused");
        assertThat(loginPage.statusCode()).isEqualTo(200);
        assertThat(loginPage.body()).contains("name=\"username\"", "name=\"password\"");
    }

    @Test
    @DisplayName("AC-004-13: signing out without an ID token leads back to the app if the session is already gone")
    void signsOutWithoutSession() throws Exception {
        HttpResponse<String> signedOut = new Browser().get("/protocol/openid-connect/logout?" + Browser.form(Map.of(
                "client_id", "taskflow-frontend",
                "post_logout_redirect_uri", APP + "/")));

        assertThat(signedOut.statusCode()).as(signedOut.body()).isEqualTo(302);
        assertThat(signedOut.headers().firstValue("Location")).hasValue(APP + "/");
    }

    private HttpResponse<String> listProjects(String accessToken) throws Exception {
        return callApi(accessToken, HttpRequest.Builder::GET);
    }

    private HttpResponse<String> callApi(String accessToken, UnaryOperator<HttpRequest.Builder> request)
            throws Exception {
        try (HttpClient http = HttpClient.newHttpClient()) {
            return http.send(
                    request.apply(HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1/projects"))
                                    .header("Authorization", "Bearer " + accessToken))
                            .build(),
                    BodyHandlers.ofString());
        }
    }

    private static String issuer() {
        return "http://localhost:" + KEYCLOAK.getMappedPort(8080) + "/realms/taskflow";
    }

    private static Map<String, Object> claims(String jwt) {
        return JsonPath.read(new String(Base64.getUrlDecoder().decode(jwt.split("\\.")[1]), UTF_8), "$");
    }

    private record Tokens(String access, String refresh, String id) {}

    /** As much of a browser as a login needs: it keeps cookies, but follows no redirects. */
    private static class Browser {

        private static final Pattern LOGIN_FORM = Pattern.compile("<form[^>]*action=\"([^\"]+)\"");

        private final HttpClient http = HttpClient.newHttpClient();
        // Java's own cookie store does not send Keycloak's "Secure" cookies to http://localhost, as browsers do.
        private final Map<String, String> cookies = new TreeMap<>();

        Tokens signIn(String username) throws Exception {
            String verifier = UUID.randomUUID().toString() + UUID.randomUUID();
            HttpResponse<String> loginPage = openLoginPage(verifier);
            assertThat(loginPage.statusCode()).as(loginPage.body()).isEqualTo(200);
            assertThat(loginPage.body()).contains("name=\"username\"", "name=\"password\"");
            Matcher loginForm = LOGIN_FORM.matcher(loginPage.body());
            assertThat(loginForm.find()).isTrue();

            HttpResponse<String> signedIn = post(
                    URI.create(loginForm.group(1).replace("&amp;", "&")),
                    Map.of("username", username, "password", PASSWORD));
            // Anything but the app's address means that Keycloak asks for something else first.
            assertThat(signedIn.headers().firstValue("Location")).hasValueSatisfying(
                    location -> assertThat(location).startsWith(APP + "/?").contains("code="));
            String code = query(signedIn.headers().firstValue("Location").orElseThrow()).get("code");

            HttpResponse<String> answer = token(Map.of(
                    "grant_type", "authorization_code",
                    "client_id", "taskflow-frontend",
                    "redirect_uri", APP + "/",
                    "code", code,
                    "code_verifier", verifier));
            assertThat(answer.statusCode()).as(answer.body()).isEqualTo(200);
            // Without this header, a real browser hides the answer from the app.
            assertThat(answer.headers().firstValue("Access-Control-Allow-Origin")).hasValue(APP);
            return new Tokens(
                    JsonPath.read(answer.body(), "$.access_token"),
                    JsonPath.read(answer.body(), "$.refresh_token"),
                    JsonPath.read(answer.body(), "$.id_token"));
        }

        HttpResponse<String> openLoginPage(String verifier) throws Exception {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(UTF_8));
            return get("/protocol/openid-connect/auth?" + form(Map.of(
                    "client_id", "taskflow-frontend",
                    "redirect_uri", APP + "/",
                    "response_type", "code",
                    "scope", "openid",
                    "code_challenge", Base64.getUrlEncoder().withoutPadding().encodeToString(hash),
                    "code_challenge_method", "S256")));
        }

        HttpResponse<String> token(Map<String, String> parameters) throws Exception {
            return post(URI.create(issuer() + "/protocol/openid-connect/token"), parameters);
        }

        HttpResponse<String> get(String path) throws Exception {
            return send(HttpRequest.newBuilder(URI.create(issuer() + path)));
        }

        private HttpResponse<String> post(URI uri, Map<String, String> parameters) throws Exception {
            return send(HttpRequest.newBuilder(uri)
                    .header("Content-Type", "application/x-www-form-urlencoded")
                    .header("Origin", uri.getPath().endsWith("/token") ? APP : "http://" + uri.getAuthority())
                    .POST(BodyPublishers.ofString(form(parameters))));
        }

        private HttpResponse<String> send(HttpRequest.Builder request) throws Exception {
            if (!cookies.isEmpty()) {
                request.header("Cookie", cookies.entrySet().stream()
                        .map(cookie -> cookie.getKey() + "=" + cookie.getValue())
                        .collect(Collectors.joining("; ")));
            }
            HttpResponse<String> response = http.send(request.build(), BodyHandlers.ofString());
            response.headers().allValues("Set-Cookie").forEach(header -> {
                String[] cookie = header.split(";", 2)[0].split("=", 2);
                if (cookie[1].isEmpty() || header.contains("Max-Age=0")) {
                    cookies.remove(cookie[0]);
                } else {
                    cookies.put(cookie[0], cookie[1]);
                }
            });
            return response;
        }

        private static String form(Map<String, String> parameters) {
            return parameters.entrySet().stream()
                    .map(entry -> entry.getKey() + "=" + URLEncoder.encode(entry.getValue(), UTF_8))
                    .collect(Collectors.joining("&"));
        }

        private static Map<String, String> query(String url) {
            Map<String, String> parameters = new HashMap<>();
            for (String parameter : URI.create(url).getRawQuery().split("&")) {
                String[] pair = parameter.split("=", 2);
                parameters.put(pair[0], URLDecoder.decode(pair[1], UTF_8));
            }
            return parameters;
        }
    }
}

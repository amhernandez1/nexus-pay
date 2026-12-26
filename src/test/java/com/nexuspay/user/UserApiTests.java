package com.nexuspay.user;

import com.nexuspay.PostgresTestConfiguration;
import com.nexuspay.user.entity.User;
import com.nexuspay.user.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@Import(PostgresTestConfiguration.class)
@ExtendWith(OutputCaptureExtension.class)
class UserApiTests {

    private static final String PASSWORD = "simulated-password-123";
    private static final String CSRF_HEADER = "X-CSRF-TOKEN";

    @Autowired
    private UserRepository users;

    @Autowired
    private ObjectMapper json;

    private MockMvc mvc;

    @BeforeEach
    void setUp(@Autowired WebApplicationContext context) {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }

    @Test
    void registersNormalizedEmailAndProtectsCredentialsInResponsesAndLogs(CapturedOutput output) throws Exception {
        String email = UUID.randomUUID() + "@example.test";
        MvcResult result = mvc.perform(registration("  " + email.toUpperCase(java.util.Locale.ROOT) + " ", PASSWORD).with(csrf()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.email").value(email))
                .andExpect(jsonPath("$.password").doesNotExist())
                .andExpect(jsonPath("$.passwordHash").doesNotExist())
                .andReturn();

        User user = users.findByEmail(email).orElseThrow();
        String hash = user.getPasswordHash();
        assertThat(hash).startsWith("$2").hasSize(60);
        assertThat(new BCryptPasswordEncoder().matches(PASSWORD, hash)).isTrue();
        assertThat(result.getResponse().getContentAsString())
                .contains(user.getId().toString()).doesNotContain(PASSWORD, hash);

        MvcResult duplicate = mvc.perform(registration(email, PASSWORD).with(csrf()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("EMAIL_ALREADY_REGISTERED"))
                .andExpect(jsonPath("$.fields[0]").value("email"))
                .andReturn();
        assertThat(duplicate.getResponse().getContentAsString()).doesNotContain(PASSWORD, hash);
        assertThat(output.getAll()).doesNotContain(PASSWORD, hash, email);
    }

    @Test
    void concurrentRegistrationsCreateExactlyOneUser() throws Exception {
        String email = UUID.randomUUID() + "@example.test";
        CyclicBarrier start = new CyclicBarrier(2);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var first = executor.submit(() -> registerTogether(start, email));
            var second = executor.submit(() -> registerTogether(start, " " + email.toUpperCase(java.util.Locale.ROOT) + " "));
            assertThat(List.of(first.get(15, TimeUnit.SECONDS), second.get(15, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(201, 409);
        }
        assertThat(users.findByEmail(email)).isPresent();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   ", "invalid", "a@@example.test", "user name@example.test"})
    void rejectsInvalidEmail(String email) throws Exception {
        mvc.perform(registration(email, PASSWORD).with(csrf()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.fields[0]").value("email"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "12345678901", "             "})
    void rejectsInvalidPassword(String password) throws Exception {
        assertInvalidPassword(password);
    }

    private void assertInvalidPassword(String password) throws Exception {
        mvc.perform(registration("invalid-password@example.test", password).with(csrf()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields[0]").value("password"));
        assertThat(users.findByEmail("invalid-password@example.test")).isEmpty();
    }

    @Test
    void enforcesTheUtf8ByteLimitOnRegistrationAndLogin() throws Exception {
        String email = UUID.randomUUID() + "@example.test";
        String password = "ñ".repeat(36);
        assertInvalidPassword(password + "a");
        mvc.perform(registration(email, password).with(csrf())).andExpect(status().isCreated());
        failedLogin(email, password + "a");
        mvc.perform(login(email, password).with(csrf())).andExpect(status().isOk());
    }

    @Test
    void rejectsMissingFieldsAndMalformedJsonWithoutEchoingTheBody() throws Exception {
        mvc.perform(post("/api/users").with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields[0]").value("email"))
                .andExpect(jsonPath("$.fields[1]").value("password"));
        MvcResult result = mvc.perform(post("/api/users").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"password\":\"" + PASSWORD + "\""))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_BODY"))
                .andReturn();
        assertThat(result.getResponse().getContentAsString()).doesNotContain(PASSWORD);
    }

    @Test
    void rejectsAnonymousIdentityRequestsWithoutRedirecting() throws Exception {
        mvc.perform(get("/api/users/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().doesNotExist("Location"))
                .andExpect(jsonPath("$.code").value("AUTHENTICATION_REQUIRED"));
    }

    @Test
    void returnsIdenticalErrorsForUnknownEmailAndIncorrectPassword() throws Exception {
        String email = UUID.randomUUID() + "@example.test";
        mvc.perform(registration(email, PASSWORD).with(csrf())).andExpect(status().isCreated());
        String incorrect = failedLogin(email, "incorrect-password");
        String unknown = failedLogin("unknown@example.test", PASSWORD);
        assertThat(incorrect).isEqualTo(unknown).doesNotContain(PASSWORD, "incorrect-password", email);
    }

    @Test
    void acceptsOnlyFormCredentialsInTheLoginBody() throws Exception {
        mvc.perform(post("/api/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.code").value("UNSUPPORTED_MEDIA_TYPE"));
        mvc.perform(login("query@example.test", PASSWORD).queryParam("email", "query@example.test").with(csrf()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_LOGIN"));
    }

    @Test
    void requiresCsrfForAllStateChanges() throws Exception {
        mvc.perform(registration("csrf@example.test", PASSWORD))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("INVALID_CSRF"));
        mvc.perform(login("csrf@example.test", PASSWORD).with(csrf().useInvalidToken()))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("INVALID_CSRF"));
        mvc.perform(post("/api/auth/logout"))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("INVALID_CSRF"));
        assertThat(users.findByEmail("csrf@example.test")).isEmpty();
    }

    @Test
    void rotatesSessionAndCsrfOnLoginAndInvalidatesSessionOnLogout() throws Exception {
        String email = UUID.randomUUID() + "@example.test";
        MvcResult tokenResponse = mvc.perform(get("/api/auth/csrf"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.headerName").value(CSRF_HEADER))
                .andReturn();
        MockHttpSession session = (MockHttpSession) tokenResponse.getRequest().getSession(false);
        String originalId = session.getId();
        String token = tokenValue(tokenResponse);

        mvc.perform(registration(email, PASSWORD).session(session).header(CSRF_HEADER, token))
                .andExpect(status().isCreated());
        mvc.perform(login(" " + email.toUpperCase(java.util.Locale.ROOT) + " ", PASSWORD).session(session).header(CSRF_HEADER, token)
                        .with(request -> {
                            request.setRequestedSessionId(originalId);
                            return request;
                        }))
                .andExpect(status().isOk())
                .andExpect(header().doesNotExist("Location"))
                .andExpect(content().string(""));
        assertThat(session.getId()).isNotEqualTo(originalId);
        User user = users.findByEmail(email).orElseThrow();
        MvcResult identity = mvc.perform(get("/api/users/me").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(user.getId().toString()))
                .andExpect(jsonPath("$.email").value(email))
                .andReturn();
        assertThat(identity.getResponse().getContentAsString()).doesNotContain(PASSWORD, user.getPasswordHash());

        mvc.perform(post("/api/auth/logout").session(session).header(CSRF_HEADER, token))
                .andExpect(status().isForbidden());
        String freshToken = tokenValue(mvc.perform(get("/api/auth/csrf").session(session))
                .andExpect(status().isOk()).andReturn());
        mvc.perform(post("/api/auth/logout").session(session).header(CSRF_HEADER, freshToken))
                .andExpect(status().isNoContent())
                .andExpect(header().doesNotExist("Location"));
        assertThat(session.isInvalid()).isTrue();
        mvc.perform(get("/api/users/me")).andExpect(status().isUnauthorized());
    }

    private int registerTogether(CyclicBarrier start, String email) throws Exception {
        start.await(5, TimeUnit.SECONDS);
        return mvc.perform(registration(email, PASSWORD).with(csrf())).andReturn().getResponse().getStatus();
    }

    private MockHttpServletRequestBuilder registration(String email, String password) {
        return post("/api/users").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(Map.of("email", email, "password", password)));
    }

    private MockHttpServletRequestBuilder login(String email, String password) {
        return post("/api/auth/login").contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .formField("email", email).formField("password", password);
    }

    private String failedLogin(String email, String password) throws Exception {
        return mvc.perform(login(email, password).with(csrf()))
                .andExpect(status().isUnauthorized())
                .andExpect(header().doesNotExist("Location"))
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"))
                .andReturn().getResponse().getContentAsString();
    }

    private String tokenValue(MvcResult response) {
        return json.readTree(response.getResponse().getContentAsByteArray()).path("token").asString();
    }
}

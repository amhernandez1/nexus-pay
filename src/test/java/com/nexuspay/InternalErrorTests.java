package com.nexuspay;

import com.nexuspay.user.service.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.util.AopTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.ObjectMapper;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doThrow;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@Import(PostgresTestConfiguration.class)
@ExtendWith(OutputCaptureExtension.class)
class InternalErrorTests {

    @MockitoSpyBean
    private UserService users;
    @Autowired
    private ObjectMapper json;

    private MockMvc mvc;
    private final String email = UUID.randomUUID() + "@example.test";
    private final String marker = UUID.randomUUID().toString();

    @BeforeEach
    void setUp(@Autowired WebApplicationContext context) {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }

    @Test
    void identifiesTheControllerAndRootCauseWithoutLoggingInput(CapturedOutput output) throws Exception {
        UserService spy = AopTestUtils.getTargetObject(users);
        var cause = new IllegalArgumentException(email);
        cause.setStackTrace(new StackTraceElement[0]);
        doThrow(new IllegalStateException(marker, cause)).when(spy).identity(email);
        var result = mvc.perform(get("/api/users/me").with(user(email))
                        .header("X-Incident-Id", marker).queryParam("detail", marker))
                .andExpect(status().isInternalServerError())
                .andReturn();
        assertSafeIncident(result, output, "UserController.currentUser",
                "java.lang.IllegalStateException", "java.lang.IllegalArgumentException");
    }

    @Test
    void identifiesInternalLoginFailuresWithoutLoggingTheCauseMessage(CapturedOutput output) throws Exception {
        UserService spy = AopTestUtils.getTargetObject(users);
        doThrow(new IllegalStateException(marker)).when(spy).loadUserByUsername(email);
        var result = mvc.perform(post("/api/auth/login").with(csrf())
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .formField("email", email).formField("password", marker))
                .andExpect(status().isInternalServerError())
                .andReturn();
        assertSafeIncident(result, output, "login",
                "org.springframework.security.authentication.InternalAuthenticationServiceException",
                "java.lang.IllegalStateException");
    }

    @Test
    void inputErrorsDoNotGenerateIncidents(CapturedOutput output) throws Exception {
        mvc.perform(post("/api/users").with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"))
                .andExpect(result -> assertThat(result.getResponse().getHeader("X-Incident-Id")).isNull());
        mvc.perform(post("/api/users").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .accept(MediaType.TEXT_PLAIN).content("{}"))
                .andExpect(status().isNotAcceptable());
        assertThat(output.getAll()).doesNotContain("incidentId=");
    }

    private void assertSafeIncident(MvcResult result, CapturedOutput output, String operation,
                                    String exception, String cause) throws Exception {
        var response = result.getResponse();
        String body = response.getContentAsString();
        String log = output.getAll();
        assertThat(log.contains(marker) || log.contains(email)).as("datos sensibles en el registro").isFalse();
        assertThat(body.contains(marker) || body.contains(email)).as("datos sensibles en la respuesta").isFalse();
        assertThat(json.readTree(body)).isEqualTo(json.readTree("""
                {"code":"INTERNAL_ERROR","message":"Ocurrió un error interno."}
                """));
        String id = response.getHeader("X-Incident-Id");
        assertThat(id).isNotNull();
        assertThat(UUID.fromString(id).toString()).isEqualTo(id).isNotEqualTo(marker);
        assertThat(log).containsOnlyOnce("incidentId=" + id)
                .contains("status=500", "operation=" + operation, "exception=" + exception, "cause=" + cause)
                .containsPattern("origin=com\\.nexuspay\\.[\\w.$]+:\\d+");
    }
}

package com.nexuspay.account;

import com.nexuspay.PostgresTestConfiguration;
import com.nexuspay.account.dto.AccountPage;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@Import(PostgresTestConfiguration.class)
class AccountApiTests {

    @Autowired
    private ObjectMapper json;

    @Autowired
    private JdbcTemplate jdbc;

    private MockMvc mvc;

    @BeforeEach
    void setUp(@Autowired WebApplicationContext context) {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }

    @Test
    void createsIndependentAccountsForTheSameOwnerAndReadsTheirBalances() throws Exception {
        MockHttpSession session = login();
        UUID owner = idOf(mvc.perform(get("/api/users/me").session(session))
                .andExpect(status().isOk()).andReturn());

        UUID first = idOf(mvc.perform(post("/api/accounts").session(session).with(csrf().asHeader()))
                .andExpect(status().isCreated()).andReturn());
        UUID second = createAccount(session);
        assertThat(first).isNotEqualTo(second);
        assertThat(jdbc.queryForList("SELECT id FROM accounts WHERE user_id = ?", UUID.class, owner))
                .containsExactlyInAnyOrder(first, second);

        for (UUID id : new UUID[]{first, second}) {
            BigDecimal stored = jdbc.queryForObject("SELECT balance FROM accounts WHERE id = ?", BigDecimal.class, id);
            assertThat(stored).isEqualTo(new BigDecimal("0.00"));
            MvcResult result = mvc.perform(get("/api/accounts/{id}/balance", id).session(session))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.balance").isNumber())
                    .andExpect(jsonPath("$.currency").value("XTS"))
                    .andExpect(jsonPath("$.userId").doesNotExist())
                    .andReturn();
            assertThat(result.getResponse().getContentAsString()).contains("\"balance\":0.00");
        }
    }

    @Test
    void hidesTheExistenceOfAnotherUsersAccount() throws Exception {
        UUID account = createAccount(login());
        MockHttpSession other = login();
        String foreign = notFound(other, account);
        String missing = notFound(other, UUID.randomUUID());
        assertThat(foreign).isEqualTo(missing).doesNotContain(account.toString());
    }

    @Test
    void rejectsInvalidAccountIds() throws Exception {
        mvc.perform(get("/api/accounts/not-a-uuid/balance").session(login()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.fields[0]").value("id"));
    }

    @Test
    void requiresAuthenticationEvenWithAValidCsrfToken() throws Exception {
        mvc.perform(post("/api/accounts").with(csrf()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTHENTICATION_REQUIRED"));
        mvc.perform(get("/api/accounts/{id}/balance", UUID.randomUUID()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTHENTICATION_REQUIRED"));
    }

    @Test
    void rejectsMissingAndInvalidCsrfTokensForAuthenticatedUsers() throws Exception {
        MockHttpSession session = login();
        mvc.perform(post("/api/accounts").session(session))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("INVALID_CSRF"));
        mvc.perform(post("/api/accounts").session(session).with(csrf().useInvalidToken()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("INVALID_CSRF"));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"userId\":\"00000000-0000-0000-0000-000000000001\"}",
            "{\"balance\":1.234}",
            "{\"currency\":\"USD\"}"
    })
    void rejectsClientSuppliedAccountFields(String body) throws Exception {
        MockHttpSession session = login();
        mvc.perform(post("/api/accounts").session(session).with(csrf().asHeader())
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
        mvc.perform(post("/api/accounts").session(session).with(csrf()).queryParam("user_id", UUID.randomUUID().toString()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
        UUID owner = idOf(mvc.perform(get("/api/users/me").session(session)).andReturn());
        assertThat(jdbc.queryForList("SELECT id FROM accounts WHERE user_id = ?", UUID.class, owner)).isEmpty();
    }

    @Test
    void listingRequiresAuthentication() throws Exception {
        mvc.perform(get("/api/accounts"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTHENTICATION_REQUIRED"));
    }

    @Test
    void emptyListExcludesOtherOwnersAndUsesDefaults() throws Exception {
        createAccount(login());
        assertThat(list(login(), null, null))
                .isEqualTo(new AccountPage(List.of(), 0, 20, 0, 0, true, true));
    }

    @Test
    void returnsOnlyTheOwnersAccountsAndTheirConfirmedBalances() throws Exception {
        MockHttpSession owner = login();
        UUID id = createAccount(owner);
        UUID foreign = createAccount(login());
        mvc.perform(post("/api/transactions/deposits").session(owner).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsBytes(Map.of("accountId", id, "amount", new BigDecimal("12.50")))))
                .andExpect(status().isCreated());
        MvcResult result = mvc.perform(get("/api/accounts").session(owner))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].id").value(id.toString()))
                .andExpect(jsonPath("$.content[0].currency").value("XTS"))
                .andExpect(jsonPath("$.content[0].balance").value(12.5))
                .andReturn();
        var body = json.readTree(result.getResponse().getContentAsByteArray());
        assertThat(body.path("content").get(0).propertyNames())
                .containsExactlyInAnyOrder("id", "currency", "balance", "createdAt");
        assertThat(body.toString()).doesNotContain(foreign.toString());
        Instant createdAt = jdbc.queryForObject("SELECT created_at FROM accounts WHERE id = ?",
                (row, index) -> row.getTimestamp(1).toInstant(), id);
        assertThat(Instant.parse(body.path("content").get(0).path("createdAt").asString())).isEqualTo(createdAt);
    }

    @Test
    void pagesByDateThenDescendingUuidEvenWhenDatesTie() throws Exception {
        MockHttpSession owner = login();
        UUID user = idOf(mvc.perform(get("/api/users/me").session(owner)).andExpect(status().isOk()).andReturn());
        List<UUID> expected = new ArrayList<>();
        List<Object[]> rows = new ArrayList<>();
        for (int i = 1; i <= 101; i++) {
            UUID id = new UUID(user.getMostSignificantBits(), i);
            rows.add(new Object[]{id, user, i == 1 ? 1 : 0});
            expected.addFirst(id);
        }
        expected.addFirst(expected.removeLast());
        jdbc.batchUpdate("""
                INSERT INTO accounts (id, user_id, created_at)
                VALUES (?, ?, TIMESTAMPTZ '2026-01-01 00:00:00+00' + ? * INTERVAL '1 day')
                """, rows);
        createAccount(login());

        AccountPage first = list(owner, 0, 100);
        AccountPage last = list(owner, 1, 100);
        assertThat(first.content()).hasSize(100);
        assertThat(last.content()).hasSize(1);
        assertThat(first.first()).isTrue();
        assertThat(first.last()).isFalse();
        assertThat(last.first()).isFalse();
        assertThat(last.last()).isTrue();
        List<UUID> actual = new ArrayList<>();
        for (AccountPage page : List.of(first, last)) {
            assertThat(page.totalElements()).isEqualTo(101);
            assertThat(page.totalPages()).isEqualTo(2);
            actual.addAll(page.content().stream().map(AccountPage.Item::id).toList());
        }
        assertThat(actual).containsExactlyElementsOf(expected);
        assertThat(list(owner, 1, null).content()).extracting(AccountPage.Item::id)
                .containsExactlyElementsOf(expected.subList(20, 40));
        assertThat(list(owner, 2, 100)).isEqualTo(new AccountPage(List.of(), 2, 100, 101, 2, false, true));
    }

    @ParameterizedTest
    @CsvSource({"page,-1", "page,107374183", "size,0", "size,101", "size,abc", "sort,id", "userId,other"})
    void rejectsInvalidListParameters(String key, String value) throws Exception {
        String field = key.equals("userId") ? "parameters" : key;
        mvc.perform(get("/api/accounts").session(login()).queryParam(key, value))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.fields[0]").value(field));
    }

    @Test
    void rejectsRepeatedAndBlankListParameters() throws Exception {
        MockHttpSession owner = login();
        for (String name : List.of("page", "size")) {
            mvc.perform(get("/api/accounts").session(owner).queryParam(name, "1", "2"))
                    .andExpect(status().isBadRequest());
            mvc.perform(get("/api/accounts").session(owner).queryParam(name, ""))
                    .andExpect(status().isBadRequest());
        }
    }

    private AccountPage list(MockHttpSession session, Integer page, Integer size) throws Exception {
        var request = get("/api/accounts").session(session);
        if (page != null) {
            request.queryParam("page", page.toString());
        }
        if (size != null) {
            request.queryParam("size", size.toString());
        }
        var response = mvc.perform(request).andExpect(status().isOk()).andReturn().getResponse();
        return json.readValue(response.getContentAsByteArray(), AccountPage.class);
    }

    private MockHttpSession login() throws Exception {
        String email = UUID.randomUUID() + "@example.test";
        String password = "simulated-password";
        mvc.perform(post("/api/users").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsBytes(Map.of("email", email, "password", password))))
                .andExpect(status().isCreated());
        MvcResult result = mvc.perform(post("/api/auth/login").with(csrf())
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .formField("email", email).formField("password", password))
                .andExpect(status().isOk()).andReturn();
        return (MockHttpSession) result.getRequest().getSession(false);
    }

    private UUID createAccount(MockHttpSession session) throws Exception {
        MvcResult result = mvc.perform(post("/api/accounts").session(session).with(csrf()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.balance").isNumber())
                .andExpect(jsonPath("$.currency").value("XTS"))
                .andExpect(jsonPath("$.userId").doesNotExist())
                .andReturn();
        assertThat(result.getResponse().getContentAsString()).contains("\"balance\":0.00");
        return idOf(result);
    }

    private UUID idOf(MvcResult result) {
        return UUID.fromString(json.readTree(result.getResponse().getContentAsByteArray()).path("id").asString());
    }

    private String notFound(MockHttpSession session, UUID id) throws Exception {
        return mvc.perform(get("/api/accounts/{id}/balance", id).session(session))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ACCOUNT_NOT_FOUND"))
                .andExpect(jsonPath("$.message").value("Cuenta no encontrada."))
                .andReturn().getResponse().getContentAsString();
    }
}

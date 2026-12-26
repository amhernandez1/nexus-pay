package com.nexuspay.transaction;

import com.nexuspay.PostgresTestConfiguration;
import com.nexuspay.transaction.dto.TransactionResponse;
import com.nexuspay.transaction.entity.MovementType;
import com.nexuspay.user.dto.RegistrationRequest;
import com.nexuspay.user.service.UserService;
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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@Import(PostgresTestConfiguration.class)
class TransactionApiTests {

    private static final String DEPOSITS = "/api/transactions/deposits";
    private static final String WITHDRAWALS = "/api/transactions/withdrawals";
    private static final String PASSWORD = "simulated-password";

    @Autowired
    private UserService users;
    @Autowired
    private ObjectMapper json;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private TransactionTemplate transaction;

    private MockMvc mvc;
    private String email;
    private MockHttpSession session;
    private UUID accountId;

    @BeforeEach
    void setUp(@Autowired WebApplicationContext context) throws Exception {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        email = registerUser();
        session = login(email);
        MvcResult created = mvc.perform(post("/api/accounts").session(session).with(csrf().asHeader()))
                .andExpect(status().isCreated()).andReturn();
        accountId = UUID.fromString(json.readTree(created.getResponse().getContentAsByteArray()).path("id").asString());
    }

    @Test
    void addsExactDecimalAmountsAndAllowsAFullWithdrawal() throws Exception {
        TransactionResponse first = successfulOperation(DEPOSITS, "0.10", MovementType.DEPOSIT, "0.10");
        TransactionResponse second = successfulOperation(DEPOSITS, "0.20", MovementType.DEPOSIT, "0.30");
        assertThat(second.movementId()).isNotEqualTo(first.movementId());
        assertState("0.30", 2, 0);
        mvc.perform(get("/api/accounts/{id}/balance", accountId).session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.currency").value("XTS"))
                .andExpect(result -> assertThat(result.getResponse().getContentAsString()).contains("\"balance\":0.30"));

        successfulOperation(WITHDRAWALS, "0.30", MovementType.WITHDRAWAL, "0.00");
        assertState("0.00", 2, 1);
    }

    @Test
    void rejectsInsufficientFundsWithoutChangingTheAccountOrRecordingAMovement() throws Exception {
        successfulOperation(DEPOSITS, "50", MovementType.DEPOSIT, "50.00");
        mvc.perform(operation(WITHDRAWALS, "50.01").session(session).with(csrf()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INSUFFICIENT_FUNDS"));
        assertState("50.00", 1, 0);
    }

    @Test
    void permitsTheExactMaximumBalanceAndRejectsTheNextCent() throws Exception {
        for (int i = 0; i < 9; i++) {
            mvc.perform(operation(DEPOSITS, "100000000.00").session(session).with(csrf()))
                    .andExpect(status().isCreated());
        }
        successfulOperation(DEPOSITS, "99999999.99", MovementType.DEPOSIT, "999999999.99");
        mvc.perform(operation(DEPOSITS, "0.01").session(session).with(csrf()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("BALANCE_LIMIT_EXCEEDED"));
        assertState("999999999.99", 10, 0);
    }

    @ParameterizedTest
    @ValueSource(strings = {"null", "-0.01", "0", "100000000.01", "1.234", "1.230"})
    void rejectsInvalidAmountsForBothOperations(String amount) throws Exception {
        for (String path : List.of(DEPOSITS, WITHDRAWALS)) {
            mvc.perform(operation(path, amount).session(session).with(csrf()))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("INVALID_INPUT"))
                    .andExpect(jsonPath("$.fields[0]").value("amount"));
        }
        assertState("0.00", 0, 0);
    }

    @Test
    void rejectsMissingFieldsAndMalformedIdentifiers() throws Exception {
        mvc.perform(post(DEPOSITS).session(session).with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields[0]").value("accountId"))
                .andExpect(jsonPath("$.fields[1]").value("amount"));
        mvc.perform(post(WITHDRAWALS).session(session).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"accountId\":\"invalid\",\"amount\":1.00}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_BODY"));
        assertState("0.00", 0, 0);
    }

    @Test
    void hidesForeignAccountsAndRejectsBothOperations() throws Exception {
        successfulOperation(DEPOSITS, "100.00", MovementType.DEPOSIT, "100.00");
        MockHttpSession other = login(registerUser());
        for (String path : List.of(DEPOSITS, WITHDRAWALS)) {
            String foreign = notFound(operation(path, "10.00").session(other));
            String missing = notFound(request(path, UUID.randomUUID(), "10.00").session(session));
            assertThat(foreign).isEqualTo(missing).doesNotContain(accountId.toString());
        }
        assertState("100.00", 1, 0);
    }

    @Test
    void distinguishesMissingAuthenticationFromInvalidCsrf() throws Exception {
        for (String path : List.of(DEPOSITS, WITHDRAWALS)) {
            mvc.perform(operation(path, "1").with(csrf()))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("AUTHENTICATION_REQUIRED"));
            mvc.perform(operation(path, "1").session(session))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("INVALID_CSRF"));
            mvc.perform(operation(path, "1").session(session).with(csrf().useInvalidToken()))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("INVALID_CSRF"));
        }
        assertState("0.00", 0, 0);
    }

    @Test
    void concurrentWithdrawalsRecheckTheBalanceAfterWaitingForTheRow() throws Exception {
        successfulOperation(DEPOSITS, "100.00", MovementType.DEPOSIT, "100.00");
        List<MvcResult> responses = concurrentOperations(WITHDRAWALS, "80.00", "80.00");
        assertThat(responses).extracting(result -> result.getResponse().getStatus()).containsExactlyInAnyOrder(201, 409);
        MvcResult rejected = responses.stream().filter(result -> result.getResponse().getStatus() == 409)
                .findFirst().orElseThrow();
        assertThat(json.readTree(rejected.getResponse().getContentAsByteArray()).path("code").asString())
                .isEqualTo("INSUFFICIENT_FUNDS");
        assertState("20.00", 1, 1);
        assertThat(jdbc.queryForObject("SELECT amount FROM movements WHERE account_id = ? AND type = 'WITHDRAWAL'",
                BigDecimal.class, accountId)).isEqualTo(new BigDecimal("80.00"));
    }

    @Test
    void concurrentDepositsPreserveBothUpdates() throws Exception {
        List<MvcResult> responses = concurrentOperations(DEPOSITS, "0.10", "0.20");
        assertThat(responses).extracting(result -> result.getResponse().getStatus()).containsExactly(201, 201);
        assertThat(responses).extracting(result -> response(result).movementId()).doesNotHaveDuplicates();
        assertState("0.30", 2, 0);
        assertThat(jdbc.queryForList("SELECT amount FROM movements WHERE account_id = ?", BigDecimal.class, accountId))
                .containsExactlyInAnyOrder(new BigDecimal("0.10"), new BigDecimal("0.20"));
    }

    private List<MvcResult> concurrentOperations(String path, String firstAmount, String secondAmount) throws Exception {
        MockHttpSession secondSession = login(email);
        try (var executor = Executors.newFixedThreadPool(2)) {
            // La tercera transacción mantiene la fila ocupada hasta que las dos solicitudes estén esperando.
            var requests = transaction.execute(status -> {
                jdbc.queryForObject("SELECT id FROM accounts WHERE id = ? FOR UPDATE", UUID.class, accountId);
                var first = executor.submit(() -> mvc.perform(operation(path, firstAmount)
                        .session(session).with(csrf().asHeader())).andReturn());
                var second = executor.submit(() -> mvc.perform(operation(path, secondAmount)
                        .session(secondSession).with(csrf().asHeader())).andReturn());
                await().atMost(5, TimeUnit.SECONDS).until(() -> jdbc.queryForObject("""
                        SELECT count(*) FROM pg_locks
                        WHERE relation = 'accounts'::regclass AND mode = 'RowShareLock'
                          AND pid IN (SELECT pid FROM pg_locks WHERE NOT granted)
                        """, Integer.class) == 2);
                return List.of(first, second);
            });
            return List.of(requests.get(0).get(10, TimeUnit.SECONDS), requests.get(1).get(10, TimeUnit.SECONDS));
        }
    }

    private TransactionResponse successfulOperation(String path, String amount, MovementType type, String balance)
            throws Exception {
        MvcResult result = mvc.perform(operation(path, amount).session(session).with(csrf().asHeader()))
                .andExpect(status().isCreated()).andReturn();
        TransactionResponse response = response(result);
        assertThat(response.accountId()).isEqualTo(accountId);
        assertThat(response.type()).isEqualTo(type);
        assertThat(response.amount()).isEqualByComparingTo(amount);
        assertThat(response.currency()).isEqualTo("XTS");
        assertThat(response.resultingBalance()).isEqualTo(new BigDecimal(balance));
        assertThat(response.movementId()).isNotNull();
        assertThat(response.createdAt()).isNotNull();
        jdbc.queryForObject("""
                SELECT account_id, type, amount, currency, created_at FROM movements WHERE id = ?
                """, (row, index) -> {
            assertThat(row.getObject("account_id", UUID.class)).isEqualTo(accountId);
            assertThat(row.getString("type")).isEqualTo(type.name());
            assertThat(row.getBigDecimal("amount")).isEqualTo(response.amount());
            assertThat(row.getString("currency")).isEqualTo(response.currency());
            assertThat(row.getObject("created_at", OffsetDateTime.class).toInstant()).isEqualTo(response.createdAt());
            return response.movementId();
        }, response.movementId());
        return response;
    }

    private void assertState(String balance, int deposits, int withdrawals) {
        assertThat(jdbc.queryForObject("SELECT balance FROM accounts WHERE id = ?", BigDecimal.class, accountId))
                .isEqualTo(new BigDecimal(balance));
        List<String> types = jdbc.queryForList("SELECT type FROM movements WHERE account_id = ?", String.class, accountId);
        assertThat(types).hasSize(deposits + withdrawals);
        assertThat(types).filteredOn("DEPOSIT"::equals).hasSize(deposits);
        assertThat(types).filteredOn("WITHDRAWAL"::equals).hasSize(withdrawals);
    }

    private TransactionResponse response(MvcResult result) {
        return json.readValue(result.getResponse().getContentAsByteArray(), TransactionResponse.class);
    }

    private String notFound(MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(request.with(csrf())).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ACCOUNT_NOT_FOUND"))
                .andReturn().getResponse().getContentAsString();
    }

    private MockHttpServletRequestBuilder operation(String path, String amount) {
        return request(path, accountId, amount);
    }

    private MockHttpServletRequestBuilder request(String path, UUID id, String amount) {
        return post(path).contentType(MediaType.APPLICATION_JSON)
                .content("{\"accountId\":\"" + id + "\",\"amount\":" + amount + "}");
    }

    private String registerUser() {
        String address = UUID.randomUUID() + "@example.test";
        users.register(new RegistrationRequest(address, PASSWORD));
        return address;
    }

    private MockHttpSession login(String address) throws Exception {
        MvcResult login = mvc.perform(post("/api/auth/login").with(csrf())
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .formField("email", address).formField("password", PASSWORD))
                .andExpect(status().isOk()).andReturn();
        return (MockHttpSession) login.getRequest().getSession(false);
    }
}

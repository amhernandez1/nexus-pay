package com.nexuspay.transaction;

import com.nexuspay.PostgresTestConfiguration;
import com.nexuspay.account.service.AccountService;
import com.nexuspay.transaction.dto.TransactionRequest;
import com.nexuspay.transaction.dto.TransferResponse;
import com.nexuspay.transaction.service.TransactionService;
import com.nexuspay.user.dto.RegistrationRequest;
import com.nexuspay.user.service.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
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
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "spring.datasource.hikari.connection-init-sql=SET statement_timeout = '10s'")
@Import(PostgresTestConfiguration.class)
class TransferApiTests {

    private static final String PATH = "/api/transactions/transfers";
    private static final String KEY = "Idempotency-Key";
    private static final String PASSWORD = "simulated-password";

    @Autowired
    private UserService users;
    @Autowired
    private AccountService accounts;
    @Autowired
    private TransactionService transactions;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private TransactionTemplate transaction;
    @Autowired
    private ObjectMapper json;

    private MockMvc mvc;
    private String email;
    private MockHttpSession session;
    private final List<UUID> participants = new ArrayList<>();
    private final List<UUID> deposits = new ArrayList<>();
    private UUID source;
    private UUID target;

    @BeforeEach
    void setUp(@Autowired WebApplicationContext context) throws Exception {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        email = register();
        session = login(email);
        source = account(email);
        target = account(email);
        fund(source, email, "100.00");
    }

    @Test
    void transfersBetweenOwnAccountsAndLinksExactlyTwoMovements() throws Exception {
        fund(target, email, "20.00");
        TransferResponse result = success(request(source, target, "30.00", "own"));
        assertThat(result.sourceAccountId()).isEqualTo(source);
        assertThat(result.targetAccountId()).isEqualTo(target);
        assertThat(result.amount()).isEqualTo(new BigDecimal("30.00"));
        assertThat(result.currency()).isEqualTo("XTS");
        assertThat(result.createdAt()).isNotNull();
        assertThat(result.resultingBalance()).isEqualTo(new BigDecimal("70.00"));
        assertBalances("70.00", "50.00");
        assertThat(balance(source).add(balance(target))).isEqualTo(new BigDecimal("120.00"));
        assertTransferCount(1);
        assertLinkedMovements(result);
    }

    @Test
    void creditsAnotherUserWithoutExposingTheRecipientsIdentityOrBalance() throws Exception {
        String recipient = register();
        target = account(recipient);
        fund(target, recipient, "25.00");
        MvcResult result = mvc.perform(request(source, target, "10", "external"))
                .andExpect(status().isCreated()).andReturn();
        String body = result.getResponse().getContentAsString();
        assertThat(body).doesNotContain(recipient, users.identity(recipient).id().toString());
        assertThat(json.readTree(body).propertyNames()).containsExactlyInAnyOrder("transferId", "sourceAccountId",
                "targetAccountId", "amount", "currency", "createdAt", "resultingBalance");
        assertBalances("90.00", "35.00");
        assertTransferCount(1);
        assertLinkedMovements(response(result));
    }

    @Test
    void hidesForeignAndMissingSourcesAndRejectsMissingTargets() throws Exception {
        String recipient = register();
        UUID foreign = account(recipient);
        fund(foreign, recipient, "50.00");
        String denied = rejected(request(foreign, target, "10", "denied"), 404, "ACCOUNT_NOT_FOUND");
        assertThat(rejected(request(UUID.randomUUID(), target, "10", "absent"), 404, "ACCOUNT_NOT_FOUND"))
                .isEqualTo(denied);
        assertThat(rejected(request(source, UUID.randomUUID(), "10", "missing"), 404, "ACCOUNT_NOT_FOUND"))
                .isEqualTo(denied);
        assertThat(balance(foreign)).isEqualTo(new BigDecimal("50.00"));
        assertBalances("100.00", "0.00");
        assertTransferCount(0);
    }

    @Test
    void rejectsIdenticalAccountsAndMissingFields() throws Exception {
        rejected(request(source, source, "1", "same"), 400, "INVALID_INPUT");
        mvc.perform(post(PATH).session(session).with(csrf()).header(KEY, "incomplete")
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields[0]").value("amount"))
                .andExpect(jsonPath("$.fields[1]").value("sourceAccountId"))
                .andExpect(jsonPath("$.fields[2]").value("targetAccountId"));
        assertBalances("100.00", "0.00");
        assertTransferCount(0);
    }

    @ParameterizedTest
    @ValueSource(strings = {"null", "-0.01", "0", "1.234", "1.230", "100000000.01"})
    void rejectsInvalidAmountsBeforeNormalization(String amount) throws Exception {
        rejected(request(source, target, amount, "bad-amount"), 400, "INVALID_INPUT");
        assertBalances("100.00", "0.00");
        assertTransferCount(0);
    }

    @Test
    void rejectsMissingInvalidAndRepeatedKeys() throws Exception {
        rejected(request(source, target, "1", null), 400, "INVALID_INPUT");
        for (String key : List.of("", " ", "a b", "a/b", "ñ", "a".repeat(129))) {
            rejected(request(source, target, "1", key), 400, "INVALID_INPUT");
        }
        rejected(request(source, target, "1", "first").header(KEY, "second"), 400, "INVALID_INPUT");
        assertBalances("100.00", "0.00");
        assertTransferCount(0);
    }

    @Test
    void distinguishesCaseAndAcceptsTheFullKeyAlphabetAndLength() throws Exception {
        String key = "A0.-_:" + "x".repeat(122);
        success(request(source, target, "10", key));
        success(request(source, target, "10", key.toLowerCase(java.util.Locale.ROOT)));
        success(request(source, target, "10", "1"));
        assertBalances("70.00", "30.00");
        assertTransferCount(3);
    }

    @Test
    void requiresAuthenticationAndValidCsrf() throws Exception {
        rejected(body(source, target, "10").header(KEY, "anon").with(csrf()), 401, "AUTHENTICATION_REQUIRED");
        rejected(body(source, target, "10").header(KEY, "csrf").session(session), 403, "INVALID_CSRF");
        rejected(body(source, target, "10").header(KEY, "csrf").session(session).with(csrf().useInvalidToken()),
                403, "INVALID_CSRF");
        assertBalances("100.00", "0.00");
        assertTransferCount(0);
    }

    @Test
    void releasesTheReservationAfterInsufficientFunds() throws Exception {
        rejected(request(source, target, "110.00", "retry"), 409, "INSUFFICIENT_FUNDS");
        assertBalances("100.00", "0.00");
        assertTransferCount(0);
        fund(source, email, "10.00");
        success(request(source, target, "110.00", "retry"));
        assertBalances("0.00", "110.00");
        assertTransferCount(1);
    }

    @Test
    void rollsBackTheDebitWhenTheDestinationWouldOverflow() throws Exception {
        for (int i = 0; i < 9; i++) {
            fund(target, email, "100000000.00");
        }
        fund(target, email, "99999999.99");
        rejected(request(source, target, "0.01", "overflow"), 409, "BALANCE_LIMIT_EXCEEDED");
        assertBalances("100.00", "999999999.99");
        assertTransferCount(0);
    }

    @Test
    void replaysTheOriginalResponseAfterTheBalanceChangesAndRejectsDifferentData() throws Exception {
        String original = created(request(source, target, "10", "repeat")).getResponse().getContentAsString();
        fund(source, email, "5.00");
        for (String amount : List.of("10.0", "10.00")) {
            assertThat(created(request(source, target, amount, "repeat")).getResponse().getContentAsString())
                    .isEqualTo(original);
        }
        rejected(request(source, target, "10.000", "repeat"), 400, "INVALID_INPUT");
        rejected(request(source, target, "11", "repeat"), 409, "IDEMPOTENCY_CONFLICT");
        rejected(request(source, account(email), "10", "repeat"), 409, "IDEMPOTENCY_CONFLICT");
        rejected(request(account(email), target, "10", "repeat"), 409, "IDEMPOTENCY_CONFLICT");
        assertBalances("95.00", "10.00");
        assertTransferCount(1);
    }

    @Test
    void scopesTheSameKeyToTheAuthenticatedUser() throws Exception {
        String recipient = register();
        target = account(recipient);
        TransferResponse first = success(request(source, target, "25", "shared"));
        TransferResponse second = success(request(target, source, "5", "shared").session(login(recipient)));
        assertThat(second.transferId()).isNotEqualTo(first.transferId());
        assertBalances("80.00", "20.00");
        assertTransferCount(2);
    }

    @Test
    @Timeout(25)
    void oppositeTransfersCompleteWithTheTotalPreserved() throws Exception {
        fund(target, email, "50.00");
        List<MvcResult> results = concurrent(request(source, target, "30", "forward"),
                request(target, source, "20", "back").session(login(email)), 2);
        assertThat(results).extracting(r -> r.getResponse().getStatus()).containsExactly(201, 201);
        assertBalances("90.00", "60.00");
        assertTransferCount(2);
        for (MvcResult result : results) {
            assertLinkedMovements(response(result));
        }
    }

    @Test
    @Timeout(25)
    void concurrentTransfersCompetingForTheSameFundsCommitOnlyOnce() throws Exception {
        UUID other = account(email);
        List<MvcResult> results = concurrent(request(source, target, "80", "one"),
                request(source, other, "80", "two").session(login(email)), 2);
        assertStatuses(results, 201, 409);
        assertThat(balance(source)).isEqualTo(new BigDecimal("20.00"));
        assertThat(List.of(balance(target), balance(other)))
                .containsExactlyInAnyOrder(new BigDecimal("80.00"), new BigDecimal("0.00"));
        assertTransferCount(1);
        TransferResponse winner = accepted(results);
        assertThat(balance(winner.targetAccountId())).isEqualTo(new BigDecimal("80.00"));
        assertLinkedMovements(winner);
    }

    @Test
    @Timeout(25)
    void concurrentIdenticalRequestsReturnTheSameOriginalResult() throws Exception {
        List<MvcResult> results = concurrent(request(source, target, "10", "duplicate"),
                request(source, target, "10.00", "duplicate").session(login(email)), 1);
        assertStatuses(results, 201, 201);
        assertThat(results.getFirst().getResponse().getContentAsString())
                .isEqualTo(results.getLast().getResponse().getContentAsString());
        assertBalances("90.00", "10.00");
        assertTransferCount(1);
        assertLinkedMovements(accepted(results));
    }

    @Test
    @Timeout(25)
    void concurrentDifferentDataWithTheSameKeyProduceAConflict() throws Exception {
        List<MvcResult> results = concurrent(request(source, target, "10", "conflict"),
                request(source, target, "20", "conflict").session(login(email)), 1);
        assertStatuses(results, 201, 409);
        TransferResponse winner = accepted(results);
        assertThat(balance(source)).isEqualTo(new BigDecimal("100.00").subtract(winner.amount()));
        assertThat(balance(target)).isEqualTo(winner.amount());
        assertThat(results).filteredOn(r -> r.getResponse().getStatus() == 409)
                .allSatisfy(r -> assertThat(r.getResponse().getContentAsString()).contains("IDEMPOTENCY_CONFLICT"));
        assertTransferCount(1);
        assertLinkedMovements(winner);
    }

    private List<MvcResult> concurrent(MockHttpServletRequestBuilder first, MockHttpServletRequestBuilder second,
                                       int expectedAccountWaiters) throws Exception {
        try (var executor = Executors.newFixedThreadPool(2)) {
            var requests = transaction.execute(status -> {
                // Retener el origen permite observar en PostgreSQL dónde espera cada solicitud.
                jdbc.queryForObject("SELECT id FROM accounts WHERE id = ? FOR UPDATE", UUID.class, source);
                var a = executor.submit(() -> mvc.perform(first).andReturn());
                var b = executor.submit(() -> mvc.perform(second).andReturn());
                await().atMost(5, TimeUnit.SECONDS).untilAsserted(() -> {
                    assertThat(waiters("idempotency_keys", "RowExclusiveLock")).isEqualTo(2);
                    assertThat(waiters("accounts", "RowShareLock")).isEqualTo(expectedAccountWaiters);
                });
                return List.of(a, b);
            });
            return List.of(requests.getFirst().get(10, TimeUnit.SECONDS), requests.getLast().get(10, TimeUnit.SECONDS));
        }
    }

    private int waiters(String table, String mode) {
        return jdbc.queryForObject("""
                SELECT count(*) FROM pg_locks
                WHERE relation = ?::regclass AND mode = ?
                  AND pid IN (SELECT pid FROM pg_locks WHERE NOT granted)
                """, Integer.class, table, mode);
    }

    private void assertStatuses(List<MvcResult> results, int first, int second) {
        assertThat(results).extracting(r -> r.getResponse().getStatus()).containsExactlyInAnyOrder(first, second);
    }

    private TransferResponse accepted(List<MvcResult> results) {
        return response(results.stream().filter(r -> r.getResponse().getStatus() == 201).findFirst().orElseThrow());
    }

    private String register() {
        String address = UUID.randomUUID() + "@example.test";
        users.register(new RegistrationRequest(address, PASSWORD));
        return address;
    }

    private MockHttpSession login(String address) throws Exception {
        MvcResult result = mvc.perform(post("/api/auth/login").with(csrf())
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .formField("email", address).formField("password", PASSWORD))
                .andExpect(status().isOk()).andReturn();
        return (MockHttpSession) result.getRequest().getSession(false);
    }

    private UUID account(String owner) {
        UUID id = accounts.create(() -> owner).id();
        participants.add(id);
        return id;
    }

    private void fund(UUID account, String owner, String amount) {
        deposits.add(transactions.deposit(new TransactionRequest(account, new BigDecimal(amount)), () -> owner)
                .movementId());
    }

    private MockHttpServletRequestBuilder body(UUID from, UUID to, String amount) {
        return post(PATH).contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"sourceAccountId":"%s","targetAccountId":"%s","amount":%s}
                        """.formatted(from, to, amount));
    }

    private MockHttpServletRequestBuilder request(UUID from, UUID to, String amount, String key) {
        var request = body(from, to, amount).session(session).with(csrf().asHeader());
        return key == null ? request : request.header(KEY, key);
    }

    private String rejected(MockHttpServletRequestBuilder request, int status, String code) throws Exception {
        return mvc.perform(request).andExpect(status().is(status)).andExpect(jsonPath("$.code").value(code))
                .andReturn().getResponse().getContentAsString();
    }

    private MvcResult created(MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(request).andExpect(status().isCreated()).andReturn();
    }

    private TransferResponse success(MockHttpServletRequestBuilder request) throws Exception {
        return response(created(request));
    }

    private TransferResponse response(MvcResult result) {
        return json.readValue(result.getResponse().getContentAsByteArray(), TransferResponse.class);
    }

    private BigDecimal balance(UUID id) {
        return jdbc.queryForObject("SELECT balance FROM accounts WHERE id = ?", BigDecimal.class, id);
    }

    private void assertBalances(String expectedSource, String expectedTarget) {
        assertThat(balance(source)).isEqualTo(new BigDecimal(expectedSource));
        assertThat(balance(target)).isEqualTo(new BigDecimal(expectedTarget));
    }

    private void assertTransferCount(int count) {
        UUID[] ids = participants.toArray(UUID[]::new);
        List<UUID> transfers = jdbc.queryForList("""
                SELECT id FROM transfers WHERE source_account_id = ANY(?) OR target_account_id = ANY(?)
                """, UUID.class, ids, ids);
        assertThat(transfers).hasSize(count);
        List<UUID> reservations = jdbc.queryForList("""
                SELECT transfer_id FROM idempotency_keys
                WHERE source_account_id = ANY(?) OR target_account_id = ANY(?) OR transfer_id = ANY(?)
                """, UUID.class, ids, ids, transfers.toArray(UUID[]::new));
        assertThat(reservations).containsExactlyInAnyOrderElementsOf(transfers);
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM idempotency_keys k
                JOIN transfers t ON t.id = k.transfer_id
                JOIN accounts a ON a.id = t.source_account_id
                WHERE t.id = ANY(?) AND k.user_id = a.user_id AND k.amount = t.amount
                  AND k.source_account_id = t.source_account_id AND k.target_account_id = t.target_account_id
                """, Integer.class, (Object) transfers.toArray(UUID[]::new))).isEqualTo(count);

        List<UUID> movements = jdbc.queryForList("""
                SELECT id FROM movements WHERE account_id = ANY(?) OR transfer_id = ANY(?)
                """, UUID.class, ids, transfers.toArray(UUID[]::new));
        assertThat(movements).hasSize(deposits.size() + 2 * count).containsAll(deposits);
        for (UUID transfer : transfers) {
            assertThat(jdbc.queryForList("""
                    SELECT m.type FROM movements m JOIN transfers t ON m.transfer_id = t.id
                    WHERE t.id = ? AND m.amount = t.amount AND m.currency = t.currency
                      AND m.created_at = t.created_at
                      AND ((m.type = 'TRANSFER_OUT' AND m.account_id = t.source_account_id)
                        OR (m.type = 'TRANSFER_IN' AND m.account_id = t.target_account_id))
                    """, String.class, transfer)).containsExactlyInAnyOrder("TRANSFER_OUT", "TRANSFER_IN");
        }
    }

    private void assertLinkedMovements(TransferResponse result) {
        List<String> rows = jdbc.query("""
                SELECT type, account_id, amount, currency FROM movements WHERE transfer_id = ?
                """, (row, i) -> {
            assertThat(row.getBigDecimal("amount")).isEqualTo(result.amount());
            assertThat(row.getString("currency")).isEqualTo("XTS");
            return row.getString("type") + ":" + row.getObject("account_id", UUID.class);
        }, result.transferId());
        assertThat(rows).containsExactlyInAnyOrder("TRANSFER_OUT:" + result.sourceAccountId(),
                "TRANSFER_IN:" + result.targetAccountId());
    }
}

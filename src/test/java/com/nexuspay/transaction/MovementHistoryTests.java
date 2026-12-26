package com.nexuspay.transaction;

import com.nexuspay.PostgresTestConfiguration;
import com.nexuspay.account.dto.BalanceResponse;
import com.nexuspay.transaction.dto.MovementHistoryPage;
import com.nexuspay.transaction.dto.MovementResponse;
import com.nexuspay.transaction.dto.TransactionRequest;
import com.nexuspay.transaction.entity.MovementType;
import com.nexuspay.transaction.service.TransactionService;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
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
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static com.nexuspay.transaction.entity.MovementType.Direction.CREDIT;
import static com.nexuspay.transaction.entity.MovementType.Direction.DEBIT;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@Import(PostgresTestConfiguration.class)
class MovementHistoryTests {

    private static final String HISTORY = "/api/accounts/{id}/movements";
    private static final String PASSWORD = "simulated-password";

    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private ObjectMapper json;
    @Autowired
    private TransactionTemplate transaction;
    @Autowired
    private TransactionService transactions;
    @Autowired
    private EntityManager entityManager;

    private MockMvc mvc;
    private Client owner;

    @BeforeEach
    void setUp(@Autowired WebApplicationContext context) throws Exception {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        owner = openAccount();
    }

    @Test
    void reconcilesBothAccountsAfterTheFullAuthenticatedFlow() throws Exception {
        Client recipient = openAccount();
        String deposit = operation("deposits", "100.00", 201);
        String withdrawal = operation("withdrawals", "15.00", 201);
        String transfer = transferTo(recipient, "30.00");
        assertThat(transferTo(recipient, "30")).isEqualTo(transfer);
        operation("withdrawals", "55.01", 409);
        String transferId = json.readTree(transfer).path("transferId").asString();

        MovementHistoryPage sent = history(owner, null, null);
        MovementHistoryPage received = history(recipient, null, null);
        assertThat(sent.content()).extracting(MovementResponse::type)
                .containsExactly(MovementType.TRANSFER_OUT, MovementType.WITHDRAWAL, MovementType.DEPOSIT);
        assertThat(sent.content()).extracting(MovementResponse::direction).containsExactly(DEBIT, DEBIT, CREDIT);
        assertThat(sent.content()).extracting(MovementResponse::amount)
                .containsExactly(new BigDecimal("30.00"), new BigDecimal("15.00"), new BigDecimal("100.00"));
        assertThat(sent.content().get(1).movementId().toString())
                .isEqualTo(json.readTree(withdrawal).path("movementId").asString());
        assertThat(sent.content().getLast().movementId().toString())
                .isEqualTo(json.readTree(deposit).path("movementId").asString());
        assertThat(sent.content().getFirst().transferId().toString()).isEqualTo(transferId);
        assertThat(received.content()).hasSize(1);
        MovementResponse incoming = received.content().getFirst();
        assertThat(incoming.type()).isEqualTo(MovementType.TRANSFER_IN);
        assertThat(incoming.direction()).isEqualTo(CREDIT);
        assertThat(incoming.transferId().toString()).isEqualTo(transferId);
        assertThat(incoming.movementId()).isNotEqualTo(sent.content().getFirst().movementId());
        assertThat(incoming.amount()).isEqualTo(new BigDecimal("30.00"));
        assertThat(incoming.createdAt()).isEqualTo(sent.content().getFirst().createdAt());
        assertThat(sent.totalElements()).isEqualTo(3);
        assertThat(received.totalElements()).isEqualTo(1);
        assertReconciled(owner, sent, "55.00");
        assertReconciled(recipient, received, "30.00");

        String raw = mvc.perform(get(HISTORY, owner.accountId()).session(owner.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].currency").value("XTS"))
                .andExpect(jsonPath("$.content[1].transferId").doesNotHaveJsonPath())
                .andExpect(jsonPath("$.content[2].transferId").doesNotHaveJsonPath())
                .andReturn().getResponse().getContentAsString();
        assertThat(raw).doesNotContain(recipient.email(), recipient.accountId().toString(), PASSWORD,
                "password", "hash", "balance", "history-transfer", "userId", "accountId");
        assertThat(history(owner, null, null)).isEqualTo(sent);
        assertThat(history(recipient, null, null)).isEqualTo(received);
        assertReconciled(owner, sent, "55.00");
        assertReconciled(recipient, received, "30.00");
        logout(owner);
        logout(recipient);
    }

    @Test
    void returnsAnEmptyPageForNewAccountsAndPagesBeyondTheEnd() throws Exception {
        assertThat(history(owner, null, null)).isEqualTo(new MovementHistoryPage(List.of(), 0, 20, 0, 0, true, true));
        operation("deposits", "1.00", 201);
        assertThat(history(owner, 5, 10)).isEqualTo(new MovementHistoryPage(List.of(), 5, 10, 1, 1, false, true));
        assertThat(history(owner, Integer.MAX_VALUE, 1))
                .isEqualTo(new MovementHistoryPage(List.of(), Integer.MAX_VALUE, 1, 1, 1, false, true));
    }

    @Test
    void pagesOneHundredAndFiftyMovementsWithoutGapsOrDuplicates() throws Exception {
        List<UUID> ordered = seedMovements();
        MovementHistoryPage first = history(owner, 0, 100);
        MovementHistoryPage last = history(owner, 1, 100);
        assertThat(first.content()).hasSize(100);
        assertThat(last.content()).hasSize(50);
        assertThat(first.first()).isTrue();
        assertThat(first.last()).isFalse();
        assertThat(last.first()).isFalse();
        assertThat(last.last()).isTrue();
        List<UUID> actual = new ArrayList<>();
        for (MovementHistoryPage page : List.of(first, last)) {
            assertThat(page.totalElements()).isEqualTo(150);
            assertThat(page.totalPages()).isEqualTo(2);
            assertThat(page.size()).isEqualTo(100);
            actual.addAll(ids(page));
        }
        assertThat(actual).doesNotHaveDuplicates().containsExactlyElementsOf(ordered);
        MovementHistoryPage defaults = history(owner, null, null);
        assertThat(defaults.page()).isZero();
        assertThat(defaults.size()).isEqualTo(20);
        assertThat(defaults.totalPages()).isEqualTo(8);
        assertThat(ids(defaults)).containsExactlyElementsOf(ordered.subList(0, 20));
        assertThat(ids(history(owner, 1, null))).containsExactlyElementsOf(ordered.subList(20, 40));
        assertThat(ids(history(owner, null, 7))).containsExactlyElementsOf(ordered.subList(0, 7));
        assertThat(ids(history(owner, 2, 7))).containsExactlyElementsOf(ordered.subList(14, 21));
        assertThat(history(owner, 2, 100)).isEqualTo(new MovementHistoryPage(List.of(), 2, 100, 150, 2, false, true));
        assertThat(balance(owner)).isEqualTo(new BigDecimal("150.00"));
        assertThat(jdbc.queryForList("SELECT id FROM movements WHERE account_id = ? ORDER BY created_at DESC, id DESC",
                UUID.class, owner.accountId())).containsExactlyElementsOf(ordered);
    }

    @ParameterizedTest
    @CsvSource({"page,-1", "page,abc", "page,1.5", "page,2147483648", "page,107374183",
            "size,0", "size,-1", "size,101", "size,abc", "size,2147483648", "sort,amount"})
    void rejectsInvalidParametersAndClientSorting(String name, String value) throws Exception {
        mvc.perform(get(HISTORY, owner.accountId()).session(owner.session()).queryParam(name, value))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.fields[0]").value(name));
    }

    @Test
    void rejectsBlankAndRepeatedParametersAndInvalidAccountIds() throws Exception {
        for (String name : List.of("page", "size")) {
            mvc.perform(get(HISTORY, owner.accountId()).session(owner.session()).queryParam(name, ""))
                    .andExpect(status().isBadRequest());
            mvc.perform(get(HISTORY, owner.accountId()).session(owner.session()).queryParam(name, "1", "2"))
                    .andExpect(status().isBadRequest());
        }
        mvc.perform(get(HISTORY, "invalid").session(owner.session()))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.fields[0]").value("id"));
    }

    @Test
    void hidesForeignAccountsAndRequiresAuthentication() throws Exception {
        operation("deposits", "10.00", 201);
        Client other = openAccount();
        String foreign = notFound(other, owner.accountId());
        String absent = notFound(other, UUID.randomUUID());
        assertThat(foreign).isEqualTo(absent).doesNotContain(owner.email(), owner.accountId().toString());
        mvc.perform(get(HISTORY, owner.accountId())).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTHENTICATION_REQUIRED"));
    }

    @Test
    @Timeout(15)
    void balanceAndHistoryOnlyShowCommittedDataDuringAConcurrentWrite() throws Exception {
        CountDownLatch written = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        try (var executor = Executors.newSingleThreadExecutor()) {
            var writer = executor.submit(() -> transaction.executeWithoutResult(status -> {
                transactions.deposit(new TransactionRequest(owner.accountId(), BigDecimal.TEN), owner::email);
                entityManager.flush();
                written.countDown();
                try {
                    if (!release.await(5, TimeUnit.SECONDS)) {
                        throw new IllegalStateException("Tiempo de espera agotado");
                    }
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException(exception);
                }
            }));
            try {
                assertThat(written.await(5, TimeUnit.SECONDS)).isTrue();
                assertThat(balance(owner)).isEqualTo(new BigDecimal("0.00"));
                assertThat(history(owner, null, null).content()).isEmpty();
            } finally {
                release.countDown();
            }
            writer.get(5, TimeUnit.SECONDS);
        }
        assertReconciled(owner, history(owner, null, null), "10.00");
    }

    private List<UUID> seedMovements() {
        // Fechas empatadas y UUID en orden distinto del de inserción para comprobar el desempate.
        OffsetDateTime base = OffsetDateTime.parse("2026-01-01T00:00:00Z");
        List<UUID> expected = new ArrayList<>();
        List<Object[]> rows = new ArrayList<>();
        for (int group = 0; group < 5; group++) {
            List<UUID> tied = new ArrayList<>();
            for (int i = 1; i <= 30; i++) {
                UUID id = new UUID(owner.accountId().getMostSignificantBits(), group * 30L + i);
                rows.add(new Object[]{id, owner.accountId(), base.minusSeconds(group)});
                tied.addFirst(id);
            }
            expected.addAll(tied);
        }
        transaction.executeWithoutResult(status -> {
            jdbc.batchUpdate("""
                    INSERT INTO movements (id, account_id, type, amount, currency, created_at)
                    VALUES (?, ?, 'DEPOSIT', 1.00, 'XTS', ?)
                    """, rows);
            jdbc.update("UPDATE accounts SET balance = 150.00 WHERE id = ?", owner.accountId());
        });
        return expected;
    }

    private List<UUID> ids(MovementHistoryPage page) {
        return page.content().stream().map(MovementResponse::movementId).toList();
    }

    private Client openAccount() throws Exception {
        String email = UUID.randomUUID() + "@example.test";
        mvc.perform(post("/api/users").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsBytes(Map.of("email", email, "password", PASSWORD))))
                .andExpect(status().isCreated());
        MvcResult login = mvc.perform(post("/api/auth/login").with(csrf())
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .formField("email", email).formField("password", PASSWORD))
                .andExpect(status().isOk()).andReturn();
        MockHttpSession session = (MockHttpSession) login.getRequest().getSession(false);
        MvcResult account = mvc.perform(post("/api/accounts").session(session).with(csrf()))
                .andExpect(status().isCreated()).andReturn();
        UUID id = UUID.fromString(json.readTree(account.getResponse().getContentAsByteArray()).path("id").asString());
        return new Client(email, session, id);
    }

    private String operation(String route, String amount, int expectedStatus) throws Exception {
        return mvc.perform(post("/api/transactions/" + route).session(owner.session()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"accountId\":\"" + owner.accountId() + "\",\"amount\":" + amount + "}"))
                .andExpect(status().is(expectedStatus)).andReturn().getResponse().getContentAsString();
    }

    private String transferTo(Client recipient, String amount) throws Exception {
        return mvc.perform(post("/api/transactions/transfers").session(owner.session()).with(csrf())
                        .header("Idempotency-Key", "history-transfer").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"sourceAccountId":"%s","targetAccountId":"%s","amount":%s}
                                """.formatted(owner.accountId(), recipient.accountId(), amount)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
    }

    private MovementHistoryPage history(Client client, Integer page, Integer size) throws Exception {
        MockHttpServletRequestBuilder request = get(HISTORY, client.accountId()).session(client.session());
        if (page != null) {
            request.queryParam("page", page.toString());
        }
        if (size != null) {
            request.queryParam("size", size.toString());
        }
        MvcResult result = mvc.perform(request).andExpect(status().isOk()).andReturn();
        return json.readValue(result.getResponse().getContentAsByteArray(), MovementHistoryPage.class);
    }

    private BigDecimal balance(Client client) throws Exception {
        MvcResult result = mvc.perform(get("/api/accounts/{id}/balance", client.accountId()).session(client.session()))
                .andExpect(status().isOk()).andReturn();
        return json.readValue(result.getResponse().getContentAsByteArray(), BalanceResponse.class).balance();
    }

    private void assertReconciled(Client client, MovementHistoryPage page, String expected) throws Exception {
        BigDecimal total = BigDecimal.ZERO;
        for (MovementResponse entry : page.content()) {
            assertThat(entry.amount()).isPositive();
            total = entry.direction() == CREDIT ? total.add(entry.amount()) : total.subtract(entry.amount());
        }
        assertThat(total).isEqualTo(new BigDecimal(expected));
        assertThat(balance(client)).isEqualTo(total);
    }

    private String notFound(Client client, UUID id) throws Exception {
        return mvc.perform(get(HISTORY, id).session(client.session())).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ACCOUNT_NOT_FOUND")).andReturn().getResponse().getContentAsString();
    }

    private void logout(Client client) throws Exception {
        mvc.perform(post("/api/auth/logout").session(client.session()).with(csrf())).andExpect(status().isNoContent());
        assertThat(client.session().isInvalid()).isTrue();
    }

    private record Client(String email, MockHttpSession session, UUID accountId) {
    }
}

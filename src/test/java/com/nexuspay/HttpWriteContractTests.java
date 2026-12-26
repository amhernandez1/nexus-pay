package com.nexuspay;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = "server.address=127.0.0.1")
@Import(PostgresTestConfiguration.class)
class HttpWriteContractTests {

    private static final String JSON = "application/json";
    private static final String JSON_FALLBACK = "application/json;charset=ISO-8859-1, application/json;q=0.5";
    private static final String TRANSFERS = "transactions/transfers";
    private static final String DEPOSITS = "transactions/deposits";
    private static final String WITHDRAWALS = "transactions/withdrawals";

    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private ObjectMapper json;
    @LocalServerPort
    private int port;

    private final HttpClient client = HttpClient.newHttpClient();
    private final String email = UUID.randomUUID() + "@example.test";
    private final String password = UUID.randomUUID().toString();
    private final String key = UUID.randomUUID().toString();
    private String cookie;
    private String csrf;
    private UUID source;
    private UUID target;

    @BeforeEach
    void startSession() throws Exception {
        refreshCsrf();
    }

    @AfterEach
    void closeClient() {
        client.close();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "text/plain", "application/xml", "application/json;q=0", "application/*;q=0", "*/*;q=0",
            "application/json;q=0, */*;q=1", "application/*;q=0, */*",
            "text/plain, application/json;q=0", "application/json;q=invalid",
            "application/json;charset=ISO-8859-1", "application/json;charset=UTF-16"
    })
    void rejectsIncompatibleResponsesBeforeWritingAndAllowsACleanRetry(String accept) throws Exception {
        rejectFormat("users", registration(), accept);
        login(JSON);
        rejectFormat("accounts", null, accept);
        openAccounts(JSON);
        rejectFormat(DEPOSITS, operation(100), accept);
        created(DEPOSITS, operation(100), JSON);
        rejectFormat(WITHDRAWALS, operation(15), accept);
        created(WITHDRAWALS, operation(15), JSON);
        rejectFormat(TRANSFERS, transfer(), accept);
        created(TRANSFERS, transfer(), JSON);
        assertFinalState();
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {
            "application/json", "application/*", "*/*", "text/plain;q=1, application/json;q=0.1",
            "application/json;q=0.2, application/*;q=0", "*/*;q=0, application/*;q=0.5",
            "text/html, */*;q=0.01", "application/json;charset=UTF-8",
            JSON_FALLBACK
    })
    void negotiatesJsonAndPreservesTheBodylessSessionEndpoints(String accept) throws Exception {
        login(accept);
        openAccounts(accept);
        created(DEPOSITS, operation(100), accept);
        created(WITHDRAWALS, operation(15), accept);
        var original = created(TRANSFERS, transfer(), accept);
        assertThat(created(TRANSFERS, transfer(), accept)).isEqualTo(original);
        assertFinalState();
        var logout = post("auth/logout", null, "text/plain");
        assertThat(logout.statusCode()).isEqualTo(204);
        assertThat(logout.body()).isEmpty();
    }

    @Test
    void rejectingAReplayPreservesTheOriginalResultAndAllRows() throws Exception {
        login(JSON);
        openAccounts(JSON);
        created(DEPOSITS, operation(100), JSON);
        created(WITHDRAWALS, operation(15), JSON);
        var original = created(TRANSFERS, transfer(), JSON);
        rejectFormat(TRANSFERS, transfer(), "*/*, application/json;q=0");
        rejectDuplicate(TRANSFERS, "{" + transferFields() + ",\"amount\":30}");
        assertThat(created(TRANSFERS, transfer(), JSON)).isEqualTo(original);
        assertFinalState();
    }

    @Test
    void rejectsDuplicateUserAndAccountPropertiesBeforeBinding() throws Exception {
        rejectDuplicate("users", """
                {"email":"%s","email":"%s","password":"%s"}
                """.formatted(email, email, password), JSON_FALLBACK);
        rejectDuplicate("users", """
                {"email":"%s","password":"%s","password":"%s"}
                """.formatted(email, password, UUID.randomUUID()));
        login(JSON);
        rejectDuplicate("accounts", """
                {"balance":0,"balance":0}
                """);
        rejectDuplicate("accounts", """
                {"extra":{"field":1,"field":2}}
                """);
        created("accounts", "{}", JSON);
    }

    @Test
    void rejectsDuplicateAmountsAndAccountIdsWithoutReservingTheKey() throws Exception {
        login(JSON);
        openAccounts(JSON);
        created(DEPOSITS, operation(100), JSON);
        for (String path : List.of(DEPOSITS, WITHDRAWALS)) {
            rejectDuplicate(path, """
                    {"accountId":"%s","accountId":"%s","amount":10}
                    """.formatted(target, source));
            rejectDuplicate(path, """
                    {"accountId":"%s","amount":10,"amount":10}
                    """.formatted(source));
            rejectDuplicate(path, """
                    {"accountId":"%s","amount":1.230,"amount":10}
                    """.formatted(source));
            rejectDuplicate(path, """
                    {"accountId":"%s","amount":10,"amount":1.230}
                    """.formatted(source));
        }
        for (String extra : List.of("\"sourceAccountId\":\"" + target + "\"",
                "\"targetAccountId\":\"" + source + "\"", "\"amount\":1.230")) {
            rejectDuplicate(TRANSFERS, "{" + extra + "," + transferFields() + "}");
            rejectDuplicate(TRANSFERS, "{" + transferFields() + "," + extra + "}");
        }
        created(WITHDRAWALS, operation(15), JSON);
        created(TRANSFERS, transfer(), JSON);
        assertFinalState();
    }

    private void rejectFormat(String path, String body, String accept) throws Exception {
        var before = state();
        var response = post(path, body, accept);
        assertThat(state()).as(path).isEqualTo(before);
        assertThat(response.statusCode()).as(path).isEqualTo(406);
        assertThat(response.body()).isEmpty();
    }

    private void rejectDuplicate(String path, String body) throws Exception {
        rejectDuplicate(path, body, JSON);
    }

    private void rejectDuplicate(String path, String body, String accept) throws Exception {
        var before = state();
        var response = post(path, body, accept);
        assertThat(state()).as(path).isEqualTo(before);
        assertThat(response.statusCode()).as(path).isEqualTo(400);
        assertThat(json.readTree(response.body())).isEqualTo(json.readTree("""
                {"code":"INVALID_BODY","message":"El cuerpo de la solicitud no es válido."}
                """));
    }

    private Map<String, List<Map<String, Object>>> state() {
        // xmin detecta también una actualización sin cambio de saldo ni de cantidad de filas.
        return Map.of(
                "users", jdbc.queryForList("SELECT id, xmin::text FROM users ORDER BY id"),
                "accounts", jdbc.queryForList("SELECT id, balance, xmin::text FROM accounts ORDER BY id"),
                "movements", jdbc.queryForList("SELECT id, xmin::text FROM movements ORDER BY id"),
                "transfers", jdbc.queryForList("SELECT id, xmin::text FROM transfers ORDER BY id"),
                "keys", jdbc.queryForList("SELECT transfer_id, xmin::text FROM idempotency_keys ORDER BY transfer_id"));
    }

    private void assertFinalState() {
        assertThat(jdbc.queryForObject("SELECT balance FROM accounts WHERE id = ?", BigDecimal.class, source))
                .isEqualTo(new BigDecimal("55.00"));
        assertThat(jdbc.queryForObject("SELECT balance FROM accounts WHERE id = ?", BigDecimal.class, target))
                .isEqualTo(new BigDecimal("30.00"));
        assertThat(jdbc.queryForList("SELECT type FROM movements WHERE account_id IN (?, ?)", String.class, source, target))
                .containsExactlyInAnyOrder("DEPOSIT", "WITHDRAWAL", "TRANSFER_OUT", "TRANSFER_IN");
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM transfers t JOIN idempotency_keys k ON k.transfer_id = t.id
                WHERE t.source_account_id = ? AND t.target_account_id = ? AND k.idempotency_key = ?
                """, Integer.class, source, target, key)).isOne();
    }

    private String registration() {
        return """
                {"email":"%s","password":"%s"}
                """.formatted(email, password);
    }

    private void login(String accept) throws Exception {
        created("users", registration(), accept);
        var response = post("auth/login", "email=" + email + "&password=" + password, "text/plain");
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).isEmpty();
        refreshCsrf();
    }

    private void openAccounts(String accept) throws Exception {
        source = UUID.fromString(json.readTree(created("accounts", null, accept)).path("id").asString());
        target = UUID.fromString(json.readTree(created("accounts", "{}", accept)).path("id").asString());
    }

    private String operation(int amount) {
        return """
                {"accountId":"%s","amount":%d}
                """.formatted(source, amount);
    }

    private String transfer() {
        return "{" + transferFields() + "}";
    }

    private String transferFields() {
        return """
                "sourceAccountId":"%s","targetAccountId":"%s","amount":30
                """.formatted(source, target);
    }

    private String created(String path, String body, String accept) throws Exception {
        var response = post(path, body, accept);
        assertThat(response.statusCode()).as(path).isEqualTo(201);
        assertThat(response.headers().firstValue("Content-Type").orElseThrow()).startsWith(JSON);
        return response.body();
    }

    private void refreshCsrf() throws Exception {
        var response = send(request("auth/csrf").GET());
        assertThat(response.statusCode()).isEqualTo(200);
        csrf = json.readTree(response.body()).path("token").asString();
    }

    private HttpResponse<String> post(String path, String body, String accept) throws Exception {
        var request = request(path).header("X-CSRF-TOKEN", csrf);
        if (accept != null) {
            request.header("Accept", accept);
        }
        if (TRANSFERS.equals(path)) {
            request.header("Idempotency-Key", key);
        }
        if (body == null) {
            return send(request.POST(HttpRequest.BodyPublishers.noBody()));
        }
        request.header("Content-Type", path.equals("auth/login") ? "application/x-www-form-urlencoded" : JSON);
        return send(request.POST(HttpRequest.BodyPublishers.ofString(body)));
    }

    private HttpRequest.Builder request(String path) {
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/" + path))
                .timeout(Duration.ofSeconds(10));
        if (cookie != null) {
            request.header("Cookie", cookie);
        }
        return request;
    }

    private HttpResponse<String> send(HttpRequest.Builder request) throws Exception {
        var response = client.send(request.build(), HttpResponse.BodyHandlers.ofString());
        response.headers().firstValue("Set-Cookie").ifPresent(value -> cookie = value.split(";", 2)[0]);
        return response;
    }
}

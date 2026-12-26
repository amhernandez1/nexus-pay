package com.nexuspay.transaction;

import com.nexuspay.PostgresTestConfiguration;
import com.nexuspay.account.service.AccountService;
import com.nexuspay.user.dto.RegistrationRequest;
import com.nexuspay.user.service.UserService;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static com.nexuspay.PostgresAssertions.assertViolation;

@SpringBootTest
@Import(PostgresTestConfiguration.class)
@Transactional
class MovementPersistenceTests {

    @Autowired
    private JdbcTemplate jdbc;
    private UUID accountId;

    @BeforeEach
    void createAccount(@Autowired UserService users, @Autowired AccountService accounts, @Autowired EntityManager jpa) {
        String email = "movement@example.test";
        users.register(new RegistrationRequest(email, "simulated-password"));
        accountId = accounts.create(() -> email).id();
        jpa.flush();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM accounts WHERE id = ?", Integer.class, accountId))
                .isOne();
    }

    @Test
    void requiresAnExistingAccount() {
        assertMovementViolation("23503", "fk_movements_account", UUID.randomUUID(), "DEPOSIT", BigDecimal.ONE, "XTS");
    }

    @Test
    void requiresAnAmount() {
        assertMovementViolation("23502", "amount", accountId, "DEPOSIT", null, "XTS");
    }

    @ParameterizedTest
    @ValueSource(strings = {"-0.01", "0.00", "100000000.01"})
    void rejectsAmountsOutsideTheAllowedRange(String amount) {
        assertMovementViolation("23514", "ck_movements_amount", accountId, "DEPOSIT", new BigDecimal(amount), "XTS");
    }

    @Test
    void rejectsUnknownTypes() {
        // El tipo desconocido incumple ambas reglas. PostgreSQL evalúa primero la referencia.
        assertMovementViolation("23514", "ck_movements_transfer_reference", accountId, "OTHER", BigDecimal.ONE, "XTS");
    }

    @Test
    void rejectsOtherCurrencies() {
        assertMovementViolation("23514", "ck_movements_currency", accountId, "WITHDRAWAL", BigDecimal.ONE, "USD");
    }

    @Test
    void indexesByAccountAndDescendingTimestampAndId() {
        assertThat(jdbc.queryForObject("""
                SELECT indexdef FROM pg_indexes
                WHERE tablename = 'movements' AND indexname = 'idx_movements_account_created_id'
                """, String.class)).contains("(account_id, created_at DESC, id DESC)");
    }

    private void assertMovementViolation(String sqlState, String expected, UUID account, String type, BigDecimal amount, String currency) {
        assertViolation(sqlState, expected, () -> jdbc.update("""
                INSERT INTO movements (id, account_id, type, amount, currency, created_at)
                VALUES (?, ?, ?, ?, ?, now())
                """, UUID.randomUUID(), account, type, amount, currency));
    }
}

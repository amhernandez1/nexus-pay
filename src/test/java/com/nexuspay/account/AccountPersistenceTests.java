package com.nexuspay.account;

import com.nexuspay.PostgresTestConfiguration;
import com.nexuspay.user.dto.RegistrationRequest;
import com.nexuspay.user.service.UserService;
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
class AccountPersistenceTests {

    @Autowired
    private JdbcTemplate jdbc;

    private UUID owner;

    @BeforeEach
    void registerOwner(@Autowired UserService users) {
        owner = users.register(new RegistrationRequest("persistence@example.test", "simulated-password")).id();
    }

    @Test
    void storesExactBalancesAtBothLimitsAndIndexesTheOwner() {
        UUID first = UUID.randomUUID();
        jdbc.update("INSERT INTO accounts (id, user_id, created_at) VALUES (?, ?, now())", first, owner);
        assertThat(jdbc.queryForObject("SELECT balance FROM accounts WHERE id = ?", BigDecimal.class, first))
                .isEqualTo(new BigDecimal("0.00"));
        assertThat(jdbc.queryForObject("SELECT currency FROM accounts WHERE id = ?", String.class, first))
                .isEqualTo("XTS");

        BigDecimal maximum = new BigDecimal("999999999.99");
        insert(owner, maximum, "XTS");
        assertThat(jdbc.queryForList("SELECT balance FROM accounts WHERE user_id = ?", BigDecimal.class, owner))
                .containsExactlyInAnyOrder(new BigDecimal("0.00"), maximum);
        assertThat(jdbc.queryForObject("""
                SELECT indexdef FROM pg_indexes WHERE tablename = 'accounts' AND indexname = 'idx_accounts_user_id'
                """, String.class)).contains("(user_id)");
    }

    @Test
    void rejectsAnUnknownOwner() {
        assertViolation("23503", "fk_accounts_user", () -> insert(UUID.randomUUID(), BigDecimal.ZERO, "XTS"));
    }

    @Test
    void rejectsANullOwner() {
        assertViolation("23502", "user_id", () -> insert(null, BigDecimal.ZERO, "XTS"));
    }

    @Test
    void rejectsNegativeBalances() {
        assertViolation("23514", "ck_accounts_balance", () -> insert(owner, new BigDecimal("-0.01"), "XTS"));
    }

    @Test
    void rejectsOverflowBeyondTheMaximumBalance() {
        assertViolation("22003", null, () -> insert(owner, new BigDecimal("1000000000.00"), "XTS"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"USD", "xts", ""})
    void rejectsOtherCurrencies(String currency) {
        assertViolation("23514", "ck_accounts_currency", () -> insert(owner, BigDecimal.ZERO, currency));
    }

    private void insert(UUID userId, BigDecimal balance, String currency) {
        jdbc.update("""
                INSERT INTO accounts (id, user_id, balance, currency, created_at) VALUES (?, ?, ?, ?, now())
                """, UUID.randomUUID(), userId, balance, currency);
    }
}

package com.nexuspay.transaction;

import com.nexuspay.PostgresTestConfiguration;
import com.nexuspay.account.service.AccountService;
import com.nexuspay.transaction.dto.TransactionRequest;
import com.nexuspay.transaction.dto.TransferRequest;
import com.nexuspay.transaction.repository.TransferRepository;
import com.nexuspay.transaction.service.TransactionService;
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
import java.security.Principal;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static com.nexuspay.PostgresAssertions.assertViolation;

@SpringBootTest
@Import(PostgresTestConfiguration.class)
@Transactional
class TransferPersistenceTests {

    @Autowired
    private JdbcTemplate jdbc;
    private UUID user;
    private UUID source;
    private UUID target;
    private final Principal owner = () -> "transfer-persistence@example.test";

    @BeforeEach
    void createAccounts(@Autowired UserService users, @Autowired AccountService accounts, @Autowired EntityManager jpa) {
        user = users.register(new RegistrationRequest(owner.getName(), "simulated-password")).id();
        source = accounts.create(owner).id();
        target = accounts.create(owner).id();
        jpa.flush();
        assertThat(jdbc.queryForList("SELECT id FROM accounts WHERE user_id = ?", UUID.class, user))
                .containsExactlyInAnyOrder(source, target);
    }

    @Test
    void rejectsTheSameSourceAndDestination() {
        assertViolation("23514", "ck_transfers_accounts", () -> insertTransfer(source, source, BigDecimal.ONE));
    }

    @ParameterizedTest
    @ValueSource(strings = {"0.00", "-0.01", "100000000.01"})
    void enforcesTheOperationRange(String amount) {
        assertViolation("23514", "ck_transfers_amount", () -> insertTransfer(source, target, new BigDecimal(amount)));
    }

    @Test
    void rejectsUnlinkedTransferMovements() {
        assertViolation("23514", "ck_movements_transfer_reference", () -> insertMovement("TRANSFER_OUT", null));
    }

    @Test
    void rejectsAnUnknownTransferReference() {
        assertViolation("23503", "movements_transfer_id_fkey", () -> insertMovement("TRANSFER_IN", UUID.randomUUID()));
    }

    @Test
    void rejectsALinkOnARegularDeposit() {
        UUID transferId = insertTransfer(source, target, BigDecimal.ONE);
        assertViolation("23514", "ck_movements_transfer_reference", () -> insertMovement("DEPOSIT", transferId));
    }

    @ParameterizedTest
    @ValueSource(strings = {"TRANSFER_IN", "TRANSFER_OUT"})
    void preventsDuplicateDirectionsForAConfirmedTransfer(String type, @Autowired TransactionService transactions,
                                                         @Autowired EntityManager jpa) {
        transactions.deposit(new TransactionRequest(source, BigDecimal.TEN), owner);
        UUID id = transactions.transfer(new TransferRequest(source, target, BigDecimal.ONE), "tx", owner).transferId();
        jpa.flush();
        assertViolation("23505", "uk_movements_transfer_type", () -> insertMovement(type, id));
    }

    @Test
    void rejectsAnUnfinishedReservationAtTheDeferredConstraintCheck(@Autowired TransferRepository transfers) {
        TransferRequest request = new TransferRequest(source, target, BigDecimal.ONE);
        assertThat(transfers.reserve(user, "pending", request, UUID.randomUUID())).isTrue();
        assertViolation("23503", "fk_idempotency_transfer", () -> jdbc.execute("SET CONSTRAINTS fk_idempotency_transfer IMMEDIATE"));
    }

    private UUID insertTransfer(UUID from, UUID to, BigDecimal amount) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO transfers (id, source_account_id, target_account_id, amount, currency, created_at, source_balance)
                VALUES (?, ?, ?, ?, 'XTS', now(), 0.00)
                """, id, from, to, amount);
        return id;
    }

    private void insertMovement(String type, UUID transferId) {
        jdbc.update("""
                INSERT INTO movements (id, account_id, type, amount, currency, created_at, transfer_id)
                VALUES (?, ?, ?, 1.00, 'XTS', now(), ?)
                """, UUID.randomUUID(), "TRANSFER_IN".equals(type) ? target : source, type, transferId);
    }
}

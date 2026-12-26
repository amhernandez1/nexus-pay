package com.nexuspay.transaction;

import com.nexuspay.PostgresTestConfiguration;
import com.nexuspay.account.service.AccountService;
import com.nexuspay.transaction.dto.MovementResponse;
import com.nexuspay.transaction.dto.TransactionRequest;
import com.nexuspay.transaction.dto.TransferRequest;
import com.nexuspay.transaction.entity.MovementType;
import com.nexuspay.transaction.service.MovementHistoryService;
import com.nexuspay.transaction.service.TransactionService;
import com.nexuspay.user.dto.RegistrationRequest;
import com.nexuspay.user.service.UserService;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.mockito.stubbing.Answer;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.util.AopTestUtils;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.context.WebApplicationContext;

import java.math.BigDecimal;
import java.security.Principal;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@Import(PostgresTestConfiguration.class)
@ExtendWith(OutputCaptureExtension.class)
class TransactionRollbackTests {

    @Autowired
    private TransactionService transactions;
    @Autowired
    private MovementHistoryService history;
    @MockitoSpyBean
    private AccountService accounts;
    @Autowired
    private UserService users;
    @Autowired
    private EntityManager entityManager;
    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void rollsBackBothWritesAfterAControlledFailureBeforeCommit() {
        String email = UUID.randomUUID() + "@example.test";
        users.register(new RegistrationRequest(email, "simulated-password"));
        Principal owner = () -> email;
        UUID accountId = accounts.create(owner).id();
        transactions.deposit(new TransactionRequest(accountId, new BigDecimal("100.00")), owner);

        AccountService spy = AopTestUtils.getTargetObject(accounts);
        TransactionRequest withdrawal = new TransactionRequest(accountId, new BigDecimal("80.00"));
        doAnswer(failBeforeCommit(() -> assertState(accountId, "20.00", 2)))
                .when(spy).debit(accountId, withdrawal.amount(), owner);

        assertThatThrownBy(() -> transactions.withdraw(withdrawal, owner))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Fallo controlado antes de confirmar");

        // Fuera de la transacción solo permanece el depósito inicial.
        assertState(accountId, "100.00", 1);
        assertThat(jdbc.queryForList("SELECT type FROM movements WHERE account_id = ?", String.class, accountId))
                .containsExactly("DEPOSIT");
    }

    @Test
    void rollsBackTheEntireTransferAndAllowsRetryWithTheSameKey() {
        String email = UUID.randomUUID() + "@example.test";
        UUID userId = users.register(new RegistrationRequest(email, "simulated-password")).id();
        Principal owner = () -> email;
        UUID source = accounts.create(owner).id();
        UUID target = accounts.create(owner).id();
        transactions.deposit(new TransactionRequest(source, new BigDecimal("100.00")), owner);
        TransferRequest request = new TransferRequest(source, target, new BigDecimal("30.00"));
        AccountService spy = AopTestUtils.getTargetObject(accounts);
        doAnswer(failBeforeCommit(() -> {
            assertState(source, "70.00", 2);
            assertState(target, "30.00", 1);
            assertTransferRecords(source, 1);
        })).doCallRealMethod().when(spy).transfer(userId, source, target, request.amount());

        assertThatThrownBy(() -> transactions.transfer(request, "retry", owner))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Fallo controlado antes de confirmar");
        assertState(source, "100.00", 1);
        assertState(target, "0.00", 0);
        assertTransferRecords(source, 0);
        assertThat(history.history(source, owner, PageRequest.of(0, 20)).content()).extracting(MovementResponse::type)
                .containsExactly(MovementType.DEPOSIT);
        assertThat(history.history(target, owner, PageRequest.of(0, 20)).content()).isEmpty();

        transactions.transfer(request, "retry", owner);
        assertState(source, "70.00", 2);
        assertState(target, "30.00", 1);
        assertTransferRecords(source, 1);
    }

    @Test
    void historyReturnsAGenericErrorAndLogsOnlyTheExceptionType(@Autowired WebApplicationContext context,
                                                                CapturedOutput output) throws Exception {
        UUID id = UUID.randomUUID();
        AccountService spy = AopTestUtils.getTargetObject(accounts);
        String detail = "detalle-simulado-reservado";
        doThrow(new IllegalStateException(detail)).when(spy).requireOwnership(eq(id), any(Principal.class));
        var mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        var result = mvc.perform(get("/api/accounts/{id}/movements", id).with(user("failure@example.test")))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
                .andExpect(jsonPath("$.message").value("Ocurrió un error interno."))
                .andReturn();
        assertThat(result.getResponse().getContentAsString()).doesNotContain(detail);
        assertThat(output.getAll()).contains("java.lang.IllegalStateException").doesNotContain(detail);
    }

    private Answer<Object> failBeforeCommit(Runnable verifyWrites) {
        return invocation -> {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void beforeCommit(boolean readOnly) {
                    entityManager.flush();
                    verifyWrites.run();
                    throw new IllegalStateException("Fallo controlado antes de confirmar");
                }
            });
            return invocation.callRealMethod();
        };
    }

    private void assertTransferRecords(UUID source, int expected) {
        assertThat(jdbc.queryForObject("SELECT count(*) FROM transfers WHERE source_account_id = ?", Integer.class, source))
                .isEqualTo(expected);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM idempotency_keys WHERE source_account_id = ?",
                Integer.class, source)).isEqualTo(expected);
    }

    @Test
    void rejectsBalanceChangesOutsideAnActiveTransaction() {
        Principal owner = () -> "outside@example.test";
        UUID accountId = UUID.randomUUID();
        assertThatThrownBy(() -> accounts.credit(accountId, BigDecimal.ONE, owner))
                .isInstanceOf(IllegalTransactionStateException.class);
        assertThatThrownBy(() -> accounts.debit(accountId, BigDecimal.ONE, owner))
                .isInstanceOf(IllegalTransactionStateException.class);
    }

    private void assertState(UUID accountId, String balance, int movements) {
        assertThat(jdbc.queryForObject("SELECT balance FROM accounts WHERE id = ?", BigDecimal.class, accountId))
                .isEqualTo(new BigDecimal(balance));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM movements WHERE account_id = ?", Integer.class, accountId))
                .isEqualTo(movements);
    }
}

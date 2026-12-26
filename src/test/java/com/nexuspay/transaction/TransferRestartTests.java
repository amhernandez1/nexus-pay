package com.nexuspay.transaction;

import com.nexuspay.NexusPayApplication;
import com.nexuspay.account.service.AccountService;
import com.nexuspay.transaction.dto.TransactionRequest;
import com.nexuspay.transaction.dto.TransferRequest;
import com.nexuspay.transaction.dto.TransferResponse;
import com.nexuspay.transaction.service.TransactionService;
import com.nexuspay.user.dto.RegistrationRequest;
import com.nexuspay.user.service.UserService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.math.BigDecimal;
import java.security.Principal;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class TransferRestartTests {

    @Test
    @Timeout(60)
    void replaysTheConfirmedTransferAfterClosingAndRestartingSpringBoot() {
        try (var postgres = new PostgreSQLContainer("postgres:17")) {
            postgres.start();
            String email = "restart@example.test";
            Principal principal = () -> email;
            TransferResponse original;
            TransferRequest request;
            try (var app = start(postgres)) {
                app.getBean(UserService.class).register(new RegistrationRequest(email, "simulated-password"));
                AccountService accounts = app.getBean(AccountService.class);
                UUID source = accounts.create(principal).id();
                UUID target = accounts.create(principal).id();
                TransactionService transactions = app.getBean(TransactionService.class);
                transactions.deposit(new TransactionRequest(source, new BigDecimal("100.00")), principal);
                request = new TransferRequest(source, target, BigDecimal.TEN);
                original = transactions.transfer(request, "restart", principal);
                transactions.deposit(new TransactionRequest(source, new BigDecimal("5.00")), principal);
            }

            try (var app = start(postgres)) {
                TransferResponse replay = app.getBean(TransactionService.class).transfer(request, "restart", principal);
                assertThat(replay).isEqualTo(original);
                assertThat(replay.resultingBalance()).isEqualTo(new BigDecimal("90.00"));
                AccountService accounts = app.getBean(AccountService.class);
                assertThat(accounts.balance(request.sourceAccountId(), principal).balance()).isEqualTo(new BigDecimal("95.00"));
                assertThat(accounts.balance(request.targetAccountId(), principal).balance()).isEqualTo(new BigDecimal("10.00"));
                JdbcTemplate jdbc = app.getBean(JdbcTemplate.class);
                assertThat(jdbc.queryForObject("SELECT count(*) FROM transfers", Integer.class)).isEqualTo(1);
                assertThat(jdbc.queryForObject("SELECT count(*) FROM idempotency_keys", Integer.class)).isEqualTo(1);
                assertThat(jdbc.queryForObject("SELECT count(*) FROM movements WHERE transfer_id IS NOT NULL", Integer.class))
                        .isEqualTo(2);
            }
        }
    }

    private ConfigurableApplicationContext start(PostgreSQLContainer postgres) {
        return SpringApplication.run(NexusPayApplication.class,
                "--server.address=127.0.0.1", "--server.port=0",
                "--spring.datasource.url=" + postgres.getJdbcUrl(),
                "--spring.datasource.username=" + postgres.getUsername(),
                "--spring.datasource.password=" + postgres.getPassword());
    }
}

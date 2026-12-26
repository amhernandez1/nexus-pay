package com.nexuspay.account.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

@Entity
@Table(name = "accounts")
public class Account {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Column(nullable = false, precision = 11, scale = MonetaryRules.SCALE)
    private BigDecimal balance;

    @Column(nullable = false, length = 3, updatable = false)
    private String currency;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected Account() {
    }

    public Account(UUID userId) {
        this.userId = Objects.requireNonNull(userId);
        this.balance = MonetaryRules.MIN_BALANCE;
        this.currency = MonetaryRules.CURRENCY;
        this.createdAt = Instant.now();
    }

    public void credit(BigDecimal amount) {
        MonetaryRules.requireValidOperationAmount(amount);
        BigDecimal result = balance.add(amount);
        if (result.compareTo(MonetaryRules.MAX_BALANCE) > 0) {
            throw new BalanceLimitExceededException();
        }
        balance = result;
    }

    public void debit(BigDecimal amount) {
        MonetaryRules.requireValidOperationAmount(amount);
        if (balance.compareTo(amount) < 0) {
            throw new InsufficientFundsException();
        }
        balance = balance.subtract(amount);
    }

    public UUID getId() {
        return id;
    }

    public UUID getUserId() {
        return userId;
    }

    public BigDecimal getBalance() {
        return balance;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public String getCurrency() {
        return currency;
    }
}

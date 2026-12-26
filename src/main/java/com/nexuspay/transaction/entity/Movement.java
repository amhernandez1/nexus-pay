package com.nexuspay.transaction.entity;

import com.nexuspay.account.entity.MonetaryRules;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.Immutable;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

@Entity
@Immutable
@Table(name = "movements")
public class Movement {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "account_id", nullable = false)
    private UUID accountId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 12)
    private MovementType type;

    @Column(name = "transfer_id")
    private UUID transferId;

    @Column(nullable = false, precision = 11, scale = MonetaryRules.SCALE)
    private BigDecimal amount;

    @Column(nullable = false, length = 3)
    private String currency;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected Movement() {
    }

    public Movement(UUID accountId, MovementType type, BigDecimal amount, String currency) {
        this(accountId, type, amount, currency, null, Instant.now().truncatedTo(ChronoUnit.MICROS));
    }

    public Movement(UUID accountId, MovementType type, BigDecimal amount, String currency,
                    UUID transferId, Instant createdAt) {
        this.accountId = accountId;
        this.type = type;
        this.amount = MonetaryRules.normalizeOperationAmount(amount);
        this.currency = currency;
        this.transferId = transferId;
        this.createdAt = createdAt;
    }

    public UUID getId() {
        return id;
    }

    public UUID getAccountId() {
        return accountId;
    }

    public UUID getTransferId() {
        return transferId;
    }

    public MovementType getType() {
        return type;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public String getCurrency() {
        return currency;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}

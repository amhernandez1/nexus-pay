package com.nexuspay.transaction.dto;

import com.nexuspay.transaction.entity.MovementType;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record TransactionResponse(
        UUID movementId,
        UUID accountId,
        MovementType type,
        BigDecimal amount,
        String currency,
        Instant createdAt,
        BigDecimal resultingBalance
) {
}

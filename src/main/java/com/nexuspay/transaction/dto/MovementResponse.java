package com.nexuspay.transaction.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.nexuspay.transaction.entity.Movement;
import com.nexuspay.transaction.entity.MovementType;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record MovementResponse(
        UUID movementId,
        MovementType type,
        BigDecimal amount,
        String currency,
        Instant createdAt,
        UUID transferId,
        MovementType.Direction direction
) {
    public static MovementResponse from(Movement movement) {
        return new MovementResponse(movement.getId(), movement.getType(), movement.getAmount(),
                movement.getCurrency(), movement.getCreatedAt(), movement.getTransferId(), movement.getType().direction());
    }
}

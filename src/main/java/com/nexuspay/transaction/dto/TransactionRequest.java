package com.nexuspay.transaction.dto;

import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.util.UUID;

public record TransactionRequest(@NotNull UUID accountId, @NotNull BigDecimal amount) {
}

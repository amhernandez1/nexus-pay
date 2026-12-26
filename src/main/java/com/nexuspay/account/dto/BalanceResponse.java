package com.nexuspay.account.dto;

import java.math.BigDecimal;

public record BalanceResponse(String currency, BigDecimal balance) {
}

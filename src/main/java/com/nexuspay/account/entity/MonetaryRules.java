package com.nexuspay.account.entity;

import java.math.BigDecimal;
import java.math.RoundingMode;

public final class MonetaryRules {

    public static final String CURRENCY = "XTS";
    public static final int SCALE = 2;
    public static final BigDecimal MIN_BALANCE = new BigDecimal("0.00");
    public static final BigDecimal MAX_BALANCE = new BigDecimal("999999999.99");
    public static final BigDecimal MAX_OPERATION_AMOUNT = new BigDecimal("100000000.00");

    private MonetaryRules() {
    }

    public static boolean isValidOperationAmount(BigDecimal amount) {
        return amount != null && amount.scale() <= SCALE && amount.signum() > 0
                && amount.compareTo(MAX_OPERATION_AMOUNT) <= 0;
    }

    public static BigDecimal normalizeOperationAmount(BigDecimal amount) {
        requireValidOperationAmount(amount);
        return amount.setScale(SCALE, RoundingMode.UNNECESSARY);
    }

    static void requireValidOperationAmount(BigDecimal amount) {
        if (!isValidOperationAmount(amount)) {
            throw new InvalidAmountException();
        }
    }
}

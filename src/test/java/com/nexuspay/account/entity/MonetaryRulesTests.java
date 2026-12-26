package com.nexuspay.account.entity;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MonetaryRulesTests {

    @ParameterizedTest
    @ValueSource(strings = {"0.01", "1", "1.2", "1.20", "100000000.00"})
    void acceptsPositiveAmountsWithinTheApprovedRange(String amount) {
        assertTrue(MonetaryRules.isValidOperationAmount(new BigDecimal(amount)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"-0.01", "0.00", "1.234", "1.230", "100000000.01"})
    void rejectsExcessScaleOrAmountsOutsideTheApprovedRange(String amount) {
        assertFalse(MonetaryRules.isValidOperationAmount(new BigDecimal(amount)));
    }

    @Test
    void rejectsMissingAmounts() {
        assertFalse(MonetaryRules.isValidOperationAmount(null));
    }
}

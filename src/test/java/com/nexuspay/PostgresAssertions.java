package com.nexuspay;

import org.postgresql.util.PSQLException;
import org.springframework.dao.DataIntegrityViolationException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

public final class PostgresAssertions {

    private PostgresAssertions() {
    }

    public static void assertViolation(String sqlState, String expected, Runnable statement) {
        assertThatThrownBy(statement::run)
                .isInstanceOf(DataIntegrityViolationException.class)
                .rootCause().isInstanceOfSatisfying(PSQLException.class, error -> {
                    assertThat(error.getSQLState()).isEqualTo(sqlState);
                    if (expected != null) {
                        var detail = error.getServerErrorMessage();
                        assertThat(detail).isNotNull();
                        assertThat("23502".equals(sqlState) ? detail.getColumn() : detail.getConstraint())
                                .isEqualTo(expected);
                    }
                });
    }
}

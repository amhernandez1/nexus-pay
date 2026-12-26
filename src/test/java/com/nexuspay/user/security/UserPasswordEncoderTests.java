package com.nexuspay.user.security;

import com.nexuspay.user.service.InvalidPasswordException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UserPasswordEncoderTests {

    private final UserPasswordEncoder encoder = new UserPasswordEncoder();

    @Test
    void countsUnicodeCodePointsAndLimitsUtf8BytesOnBothOperations() {
        String minimum = "a".repeat(12);
        String maximum = "ñ".repeat(36);
        assertTrue(encoder.matches(minimum, encoder.encode(minimum)));
        String hash = encoder.encode(maximum);
        assertTrue(encoder.matches(maximum, hash));
        assertFalse(encoder.matches(maximum + "a", hash));
        assertThrows(InvalidPasswordException.class, () -> encoder.encode(maximum + "a"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"12345678901", "              ", "😀😀😀😀😀😀"})
    void rejectsShortOrBlankPasswords(String password) {
        assertThrows(InvalidPasswordException.class, () -> encoder.encode(password));
    }
}

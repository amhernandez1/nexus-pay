package com.nexuspay.user.security;

import com.nexuspay.user.service.InvalidPasswordException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;

@Component
public class UserPasswordEncoder extends BCryptPasswordEncoder {

    @Override
    protected String encodeNonNullPassword(String password) {
        if (!isValid(password)) {
            throw new InvalidPasswordException();
        }
        return super.encodeNonNullPassword(password);
    }

    @Override
    protected boolean matchesNonNull(String password, String hash) {
        return isValid(password) && super.matchesNonNull(password, hash);
    }

    private boolean isValid(String password) {
        return password.length() <= 72
                && !password.isBlank()
                && password.codePointCount(0, password.length()) >= 12
                && StandardCharsets.UTF_8.newEncoder().canEncode(password)
                && password.getBytes(StandardCharsets.UTF_8).length <= 72;
    }
}

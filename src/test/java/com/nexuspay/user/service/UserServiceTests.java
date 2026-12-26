package com.nexuspay.user.service;

import com.nexuspay.user.dto.RegistrationRequest;
import com.nexuspay.user.entity.User;
import com.nexuspay.user.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UserServiceTests {

    @Mock
    private UserRepository users;

    @Mock
    private PasswordEncoder encoder;

    @Test
    void registersNormalizedEmailAndOnlyPersistsTheEncodedPassword() {
        UserService service = new UserService(users, encoder);
        RegistrationRequest request = new RegistrationRequest("  Demo@Example.TEST ", "simulated-password");
        when(encoder.encode(request.password())).thenReturn("encoded-value");

        service.register(request);

        ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
        verify(users).saveAndFlush(saved.capture());
        assertEquals("demo@example.test", saved.getValue().getEmail());
        assertEquals("encoded-value", saved.getValue().getPasswordHash());
        assertFalse(request.toString().contains(request.password()));
    }

    @Test
    void resolvesTheSameIdentityForDifferentEmailForms() {
        UserService service = new UserService(users, encoder);
        User user = new User("demo@example.test", "encoded-value");
        when(users.findByEmail(user.getEmail())).thenReturn(Optional.of(user));

        assertEquals(user.getEmail(), service.loadUserByUsername(" Demo@Example.TEST ").getUsername());
        assertEquals(user.getEmail(), service.identity(user.getEmail()).email());
        assertThrows(UsernameNotFoundException.class, () -> service.loadUserByUsername("absent@example.test"));
    }
}

package com.nexuspay.user.service;

import com.nexuspay.user.dto.RegistrationRequest;
import com.nexuspay.user.dto.UserResponse;
import com.nexuspay.user.entity.User;
import com.nexuspay.user.repository.UserRepository;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.Principal;
import java.util.UUID;

@Service
public class UserService implements UserDetailsService, UserIdentity {

    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;

    public UserService(UserRepository users, PasswordEncoder passwordEncoder) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
    }

    @Transactional
    public UserResponse register(RegistrationRequest request) {
        User user = new User(request.email(), passwordEncoder.encode(request.password()));
        try {
            users.saveAndFlush(user);
        } catch (DataIntegrityViolationException exception) {
            if (exception.getCause() instanceof ConstraintViolationException violation
                    && "uk_users_email".equals(violation.getConstraintName())) {
                throw new DuplicateEmailException();
            }
            throw exception;
        }
        return new UserResponse(user.getId(), user.getEmail());
    }

    @Override
    @Transactional(readOnly = true)
    public UserDetails loadUserByUsername(String email) {
        User user = findByEmail(email);
        return org.springframework.security.core.userdetails.User.withUsername(user.getEmail())
                .password(user.getPasswordHash())
                .roles("USER")
                .build();
    }

    @Transactional(readOnly = true)
    public UserResponse identity(String email) {
        User user = findByEmail(email);
        return new UserResponse(user.getId(), user.getEmail());
    }

    @Override
    @Transactional(readOnly = true)
    public UUID userId(Principal principal) {
        return findByEmail(principal.getName()).getId();
    }

    private User findByEmail(String email) {
        return users.findByEmail(User.normalizeEmail(email))
                .orElseThrow(() -> new UsernameNotFoundException("Usuario no encontrado"));
    }
}

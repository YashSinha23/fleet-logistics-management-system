package com.logisticfleet.authservice.auth;

import com.logisticfleet.authservice.user.UserAccount;
import com.logisticfleet.authservice.user.UserRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.sql.SQLException;

@Service
public class RegistrationService {

    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;

    private final JwtTokenService tokens;

    public RegistrationService(UserRepository users, PasswordEncoder passwordEncoder,
                               JwtTokenService tokens) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.tokens = tokens;
    }

    @Transactional
    public RegisterResponse register(RegisterRequest request) {
        if (request.password().getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Password is too long");
        }

        if (users.existsByEmailIgnoreCase(request.email())) {
            throw duplicateEmail();
        }

        UserAccount account = new UserAccount(
                request.email(),
                passwordEncoder.encode(request.password()),
                request.fullName());

        try {
            UserAccount saved = users.saveAndFlush(account);
            LoginResponse session = tokens.issue(saved);
            return new RegisterResponse(saved.getId(), saved.getEmail(), saved.getRole(),
                    session.accessToken(), session.tokenType(), session.expiresAt());
        } catch (DataIntegrityViolationException exception) {
            if (isUniqueViolation(exception)) {
                throw duplicateEmail();
            }
            throw exception;
        }
    }

    private ResponseStatusException duplicateEmail() {
        return new ResponseStatusException(
                HttpStatus.CONFLICT, "Email already registered");
    }

    private boolean isUniqueViolation(Throwable error) {
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (cause instanceof SQLException sql
                    && "23505".equals(sql.getSQLState())) {
                return true;
            }
        }
        return false;
    }
}
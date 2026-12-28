package com.logisticfleet.authservice;

import com.logisticfleet.authservice.auth.RegisterRequest;
import com.logisticfleet.authservice.auth.RegistrationService;
import com.logisticfleet.authservice.user.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncodingException;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@SpringBootTest
@ActiveProfiles("test")
class RegistrationRollbackTests {
    @MockitoBean private JwtEncoder encoder;
    @Autowired private RegistrationService registration;
    @Autowired private UserRepository users;

    @Test
    void signingFailureLeavesEmailAvailableForRetry() {
        String email = UUID.randomUUID() + "@example.test";
        when(encoder.encode(any())).thenThrow(new JwtEncodingException("Simulated signing failure"));
        var request = new RegisterRequest("Test Customer", email, "ExamplePassphrase123!");

        assertThrows(JwtEncodingException.class, () -> registration.register(request));
        assertFalse(users.existsByEmailIgnoreCase(email));
    }
}

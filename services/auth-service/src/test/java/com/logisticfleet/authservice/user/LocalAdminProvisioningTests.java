package com.logisticfleet.authservice.user;

import jakarta.validation.Validation;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class LocalAdminProvisioningTests {
    private static final ValidatorFactory VALIDATORS = Validation.buildDefaultValidatorFactory();
    private static final String EMAIL = "admin@example.test";
    private static final String PASSWORD = "ExamplePassphrase123!";
    private final UserRepository users = mock(UserRepository.class);
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder(4);

    @AfterAll
    static void closeFactory() {
        VALIDATORS.close();
    }

    private ApplicationRunner runner(String email, String password) {
        return new LocalAdminProvisioning().provisionLocalAdmin(
                users, encoder, VALIDATORS.getValidator(), email, password);
    }

    @Test
    void rejectsInvalidSettingsBeforeWriting() {
        assertThrows(IllegalStateException.class, () -> runner("", PASSWORD).run(null));
        assertThrows(IllegalStateException.class, () -> runner(EMAIL, "short").run(null));
        assertThrows(IllegalStateException.class, () -> runner(EMAIL, "é".repeat(37)).run(null));
        verifyNoInteractions(users);
    }

    @Test
    void neverPromotesAnExistingCustomer() {
        var customer = new UserAccount(EMAIL, encoder.encode(PASSWORD));
        when(users.findByEmailIgnoreCase(EMAIL)).thenReturn(Optional.of(customer));
        assertThrows(IllegalStateException.class, () -> runner(" ADMIN@example.test ", PASSWORD).run(null));
        assertEquals(Role.CUSTOMER, customer.getRole());
        verify(users, never()).saveAndFlush(any());
    }

    @Test
    void repeatedSetupDoesNotResetCredentials() throws Exception {
        var admin = UserAccount.localAdmin(EMAIL, encoder.encode(PASSWORD));
        when(users.findByEmailIgnoreCase(EMAIL)).thenReturn(Optional.of(admin));
        runner(EMAIL, PASSWORD).run(null);
        assertThrows(IllegalStateException.class, () -> runner(EMAIL, PASSWORD + "changed").run(null));
        verify(users, never()).saveAndFlush(any());
    }
}

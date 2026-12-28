package com.logisticfleet.authservice.user;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import jakarta.validation.Validator;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.nio.charset.StandardCharsets;

@Configuration(proxyBeanMethods = false)
@Profile("local-admin")
class LocalAdminProvisioning {

    private record AdminCredentials(
            @NotBlank @Email @Size(max = 320) String email,
            @NotBlank @Size(min = 12) String password) {
        AdminCredentials {
            email = email == null ? null : email.strip().toLowerCase(java.util.Locale.ROOT);
        }
    }

    @Bean
    ApplicationRunner provisionLocalAdmin(
            UserRepository users, PasswordEncoder encoder, Validator validator,
            @Value("${LOCAL_ADMIN_EMAIL:}") String email,
            @Value("${LOCAL_ADMIN_PASSWORD:}") String password) {
        return args -> {
            var request = new AdminCredentials(email, password);
            if (!validator.validate(request).isEmpty()
                    || password.getBytes(StandardCharsets.UTF_8).length > 72) {
                throw new IllegalStateException("Set valid LOCAL_ADMIN_EMAIL and LOCAL_ADMIN_PASSWORD for local-admin");
            }
            var existing = users.findByEmailIgnoreCase(request.email());
            if (existing.isPresent()) {
                UserAccount account = existing.get();
                if (account.getRole() != Role.ADMIN || !account.isEnabled()
                        || !encoder.matches(password, account.getPasswordHash())) {
                    throw new IllegalStateException("Local admin conflicts with an existing account. No changes made.");
                }
                return;
            }
            users.saveAndFlush(UserAccount.localAdmin(request.email(), encoder.encode(password)));
        };
    }
}

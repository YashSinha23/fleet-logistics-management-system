package com.logisticfleet.authservice.auth;

import com.logisticfleet.authservice.user.Role;
import com.logisticfleet.authservice.user.UserAccount;
import com.logisticfleet.authservice.user.UserRepository;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/auth/me")
public class CustomerProfileController {
    private final UserRepository users;

    public CustomerProfileController(UserRepository users) {
        this.users = users;
    }

    public record Profile(UUID id, String email, String fullName, boolean profileComplete) {
        static Profile from(UserAccount account) {
            String name = account.getFullName();
            return new Profile(account.getId(), account.getEmail(), name, name != null && !name.isBlank());
        }
    }

    public record UpdateName(@NotBlank @Size(max = 150) String fullName) {
        public UpdateName {
            fullName = fullName == null ? null : fullName.strip();
        }
    }

    @GetMapping
    @Transactional(readOnly = true)
    public Profile read(@AuthenticationPrincipal Jwt jwt) {
        return Profile.from(customer(jwt));
    }

    @PatchMapping
    @Transactional
    public Profile update(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody UpdateName request) {
        UserAccount account = customer(jwt);
        account.rename(request.fullName());
        return Profile.from(account);
    }

    private UserAccount customer(Jwt jwt) {
        return users.findById(UUID.fromString(jwt.getSubject()))
                .filter(UserAccount::isEnabled)
                .filter(account -> account.getRole() == Role.CUSTOMER)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN));
    }
}

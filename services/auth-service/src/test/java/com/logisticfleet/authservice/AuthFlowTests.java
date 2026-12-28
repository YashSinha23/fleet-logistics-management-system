package com.logisticfleet.authservice;

import com.logisticfleet.authservice.auth.JwksController;
import com.logisticfleet.authservice.auth.LoginRequest;
import com.logisticfleet.authservice.auth.LoginResponse;
import com.logisticfleet.authservice.auth.LoginService;
import com.logisticfleet.authservice.auth.RegisterRequest;
import com.logisticfleet.authservice.auth.RegisterResponse;
import com.logisticfleet.authservice.auth.RegistrationService;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class AuthFlowTests {

    @Autowired
    private RegistrationService registration;

    @Autowired
    private LoginService loginService;

    @Autowired
    private JwksController jwksController;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private EntityManager entityManager;

    @Test
    void registrationIssuesVerifiableCustomerTokenWithoutLogin() throws Exception {
        RegisterResponse user = registration.register(new RegisterRequest(
                "New Customer", UUID.randomUUID() + "@example.test", "ExamplePassphrase123!"));
        verifySession(user, new LoginResponse(user.accessToken(), user.tokenType(), user.expiresAt()));
    }

    @Test
    void issuedTokenVerifiesWithPublishedPublicKey() throws Exception {
        String email = "jwt-" + UUID.randomUUID() + "@example.test";
        String password = "ExamplePassphrase123!";

        RegisterResponse user = registration.register(
                new RegisterRequest("Test Customer", email, password));
        LoginResponse login = loginService.login(
                new LoginRequest(email, password));

        verifySession(user, login);
    }

    private void verifySession(RegisterResponse user, LoginResponse login) throws Exception {
        RSAKey publishedKey = (RSAKey) JWKSet
                .parse(jwksController.jwks())
                .getKeyByKeyId("auth-local-1");

        assertFalse(publishedKey.isPrivate());

        JwtDecoder decoder = NimbusJwtDecoder
                .withPublicKey(publishedKey.toRSAPublicKey())
                .build();

        Jwt verified = decoder.decode(login.accessToken());

        assertEquals("Bearer", login.tokenType());
        assertEquals(verified.getExpiresAt().getEpochSecond(), login.expiresAt().getEpochSecond());
        assertFalse(verified.hasClaim("email"));
        assertFalse(verified.hasClaim("fullName"));
        assertEquals(user.id().toString(), verified.getSubject());
        assertEquals("CUSTOMER", verified.getClaimAsString("role"));
        assertEquals("http://localhost:8081", verified.getIssuer().toString());
        assertTrue(verified.getAudience().contains("fleet-logistics-api"));
        assertEquals("auth-local-1", verified.getHeaders().get("kid"));
        assertEquals(1800,
                Duration.between(verified.getIssuedAt(), verified.getExpiresAt())
                        .getSeconds());

        String[] parts = login.accessToken().split("\\.");
        String changedSignature =
                (parts[2].startsWith("A") ? "B" : "A") + parts[2].substring(1);
        String tampered = parts[0] + "." + parts[1] + "." + changedSignature;

        assertThrows(JwtException.class, () -> decoder.decode(tampered));
    }

    @Test
    void invalidAndDisabledAccountsGetTheSameUnauthorizedResponse() {
        String email = "login-" + UUID.randomUUID() + "@example.test";
        String password = "ExamplePassphrase123!";

        RegisterResponse user = registration.register(
                new RegisterRequest("Test Customer", email, password));

        String wrongPassword = rejection(
                new LoginRequest(email, "incorrect-password"));
        String unknownEmail = rejection(
                new LoginRequest("missing-" + UUID.randomUUID() + "@example.test",
                        password));

        jdbc.update("UPDATE users SET enabled = FALSE WHERE id = ?", user.id());
        entityManager.clear();

        String disabled = rejection(new LoginRequest(email, password));

        assertEquals(wrongPassword, unknownEmail);
        assertEquals(wrongPassword, disabled);
    }

    private String rejection(LoginRequest request) {
        ResponseStatusException error = assertThrows(
                ResponseStatusException.class,
                () -> loginService.login(request));
        assertEquals(HttpStatus.UNAUTHORIZED, error.getStatusCode());
        return error.getReason();
    }
}
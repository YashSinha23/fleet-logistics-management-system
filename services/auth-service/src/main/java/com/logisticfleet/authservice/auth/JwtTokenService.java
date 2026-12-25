package com.logisticfleet.authservice.auth;

import com.logisticfleet.authservice.user.UserAccount;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

@Service
public class JwtTokenService {

    private final JwtEncoder encoder;
    private final String issuer;
    private final String audience;
    private final String keyId;

    public JwtTokenService(
            JwtEncoder encoder,
            @Value("${auth.jwt.issuer}") String issuer,
            @Value("${auth.jwt.audience}") String audience,
            @Value("${auth.jwt.key-id}") String keyId
    ) {
        this.encoder = encoder;
        this.issuer = issuer;
        this.audience = audience;
        this.keyId = keyId;
    }

    public LoginResponse issue(UserAccount user) {
        return issue(user.getId().toString(), user.getRole().name(), 30);
    }

    LoginResponse issueTracking() {
        return issue("tracking-service", "TRACKING_SERVICE", 2);
    }

    private LoginResponse issue(String subject, String role, int minutes) {
        Instant issuedAt = Instant.now();
        Instant expiresAt = issuedAt.plus(minutes, ChronoUnit.MINUTES);

        JwsHeader header = JwsHeader.with(SignatureAlgorithm.RS256)
                .keyId(keyId)
                .build();

        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(issuer)
                .subject(subject)
                .audience(List.of(audience))
                .issuedAt(issuedAt)
                .expiresAt(expiresAt)
                .claim("role", role)
                .build();

        Jwt token = encoder.encode(JwtEncoderParameters.from(header, claims));
        return new LoginResponse(token.getTokenValue(), "Bearer", expiresAt);
    }
}
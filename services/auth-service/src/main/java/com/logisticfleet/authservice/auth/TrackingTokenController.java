package com.logisticfleet.authservice.auth;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

@RestController
class TrackingTokenController {
    private final JwtTokenService tokens;
    private final String key;

    TrackingTokenController(JwtTokenService tokens, @Value("${TRACKING_SERVICE_KEY:}") String key) {
        this.tokens = tokens;
        this.key = key;
    }

    @PostMapping("/internal/v1/tracking-token")
    LoginResponse issue(@RequestHeader(value = "X-Tracking-Key", defaultValue = "") String supplied) {
        if (key.isBlank() || !MessageDigest.isEqual(key.getBytes(StandardCharsets.UTF_8),
                supplied.getBytes(StandardCharsets.UTF_8))) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        }
        return tokens.issueTracking();
    }
}

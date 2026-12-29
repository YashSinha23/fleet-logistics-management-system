package com.logisticfleet.orderservice.order;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

@Component
class BookingProfileCheck {
    private final RestClient auth;

    BookingProfileCheck(@Value("${AUTH_SERVICE_URL:http://127.0.0.1:8081}") String url) {
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(1500);
        factory.setReadTimeout(2500);
        auth = RestClient.builder().baseUrl(url).requestFactory(factory).build();
    }

    private record Status(UUID id, Boolean profileComplete, String fullName) {}

    String requireSenderName(UUID customerId, String token) {
        Status status;
        try {
            status = auth.get().uri("/api/v1/auth/me")
                    .headers(headers -> headers.setBearerAuth(token))
                    .retrieve().body(Status.class);
        } catch (RestClientResponseException failure) {
            int code = failure.getStatusCode().value();
            if (code == 401 || code == 403) {
                throw new ResponseStatusException(failure.getStatusCode());
            }
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE);
        } catch (RestClientException failure) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE);
        }
        if (status == null || !customerId.equals(status.id()) || status.profileComplete() == null) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE);
        }
        if (!status.profileComplete()) {
            throw new IncompleteProfile();
        }
        String name = status.fullName();
        if (name == null || name.isBlank() || name.strip().length() > 150) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE);
        }
        return name.strip();
    }

    static class IncompleteProfile extends RuntimeException {}
}

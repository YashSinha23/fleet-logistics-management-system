package com.logisticfleet.fleetassignmentservice.assignment;

import com.logisticfleet.fleetassignmentservice.catalog.FleetCatalogRepository;
import com.logisticfleet.fleetassignmentservice.driver.DriverStateRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class AssignmentApiIntegrationTests {

    private static final String URL =
            "/api/v1/fleet/assignments";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private FleetCatalogRepository catalog;

    @Autowired
    private DriverStateRepository driverState;

    @Autowired
    private AssignmentRepository assignments;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @Test
    void missingTokenReturnsUnauthorized() throws Exception {
        mvc.perform(post(URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request(UUID.randomUUID(), -33.8688)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void customerCannotAssignDriver() throws Exception {
        mvc.perform(post(URL)
                        .header(
                                HttpHeaders.AUTHORIZATION,
                                authorization("CUSTOMER")
                        )
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request(UUID.randomUUID(), -33.8688)))
                .andExpect(status().isForbidden());
    }

    @Test
    void adminCannotAssignDriver() throws Exception {
        mvc.perform(post(URL)
                        .header(
                                HttpHeaders.AUTHORIZATION,
                                authorization("ADMIN")
                        )
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request(UUID.randomUUID(), -33.8688)))
                .andExpect(status().isForbidden());
    }

    @Test
    void invalidLatitudeReturnsBadRequest() throws Exception {
        mvc.perform(post(URL)
                        .header(
                                HttpHeaders.AUTHORIZATION,
                                authorization("DISPATCHER")
                        )
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request(UUID.randomUUID(), 91)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void dispatcherCanAssignAndRetry() throws Exception {

        UUID orderId = UUID.randomUUID();
        UUID driverId = UUID.randomUUID();

        catalog.insertDriver(
                driverId,
                "Dispatcher API Test Driver",
                true
        );

        driverState.recordLocation(
                driverId,
                -33.8680,
                151.2093,
                OffsetDateTime.now(ZoneOffset.UTC)
        );

        driverState.setAvailable(driverId, true);

        String token = authorization("DISPATCHER");

        String body = request(orderId, -33.8688);

        mvc.perform(post(URL)
                        .header(HttpHeaders.AUTHORIZATION, token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.outcome")
                        .value("ASSIGNED"))
                .andExpect(jsonPath("$.assignment.driverId")
                        .value(driverId.toString()))
                .andExpect(jsonPath("$.assignment.status")
                        .value("ACTIVE"));

        Assignment saved = assignments
                .findActiveByOrderId(orderId)
                .orElseThrow();

        mvc.perform(post(URL)
                        .header(HttpHeaders.AUTHORIZATION, token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.assignment.id")
                        .value(saved.id().toString()));
    }

    @Test
    void noEligibleDriverReturnsNormalOutcome() throws Exception {

        UUID orderId = UUID.randomUUID();

        mvc.perform(post(URL)
                        .header(
                                HttpHeaders.AUTHORIZATION,
                                authorization("DISPATCHER")
                        )
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request(orderId, -70.0)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.outcome")
                        .value("NO_DRIVER_AVAILABLE"))
                .andExpect(jsonPath("$.assignment")
                        .doesNotExist());
    }

    private String authorization(String role) {

        String token = "test-token-" + role;

        Jwt jwt = Jwt.withTokenValue(token)
                .header("alg", "RS256")
                .subject(UUID.randomUUID().toString())
                .claim("role", role)
                .build();

        when(jwtDecoder.decode(token)).thenReturn(jwt);

        return "Bearer " + token;
    }

    private String request(UUID orderId, double latitude) {

        return """
                {
                    "orderId": "%s",
                    "pickupLatitude": %s,
                    "pickupLongitude": 151.2093
                }
                """.formatted(orderId, latitude);
    }
}
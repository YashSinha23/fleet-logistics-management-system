package com.logisticfleet.orderservice.location;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@ActiveProfiles("test")
@AutoConfigureMockMvc
class AutocompleteTests {
    private static final String PATH = "/api/v1/orders/locations/autocomplete";
    @Autowired MockMvc mvc;
    @Autowired JsonMapper json;
    @MockitoBean GeoapifyClient client;
    @MockitoBean JwtDecoder decoder;

    private String bearer(String role) {
        when(decoder.decode(role)).thenReturn(Jwt.withTokenValue(role).header("alg", "RS256")
                .subject("user").claim("role", role).build());
        return "Bearer " + role;
    }

    @Test
    void onlyCustomersCanSearch() throws Exception {
        mvc.perform(get(PATH).param("text", "350 Fifth")).andExpect(status().isUnauthorized());
        for (String role : new String[]{"ADMIN", "DISPATCHER", "TRACKING_SERVICE"}) {
            mvc.perform(get(PATH).param("text", "350 Fifth").header("Authorization", bearer(role)))
                    .andExpect(status().isForbidden());
        }
        verifyNoInteractions(client);
    }

    @Test
    void invalidQueriesNeverReachProvider() throws Exception {
        String auth = bearer("CUSTOMER");
        mvc.perform(get(PATH).header("Authorization", auth)).andExpect(status().isBadRequest());
        for (String text : new String[]{"", "    ", " ab ", "a\nbc", "x".repeat(151)}) {
            mvc.perform(get(PATH).param("text", text).header("Authorization", auth))
                    .andExpect(status().isBadRequest());
        }
        verifyNoInteractions(client);
    }

    @Test
    void customerReceivesOnlyUniqueUsableLocations() throws Exception {
        when(client.get(GeoapifyClient.Operation.AUTOCOMPLETE, Map.of("text", "350 Fifth",
                "lang", "en", "limit", "5", "filter", "rect:-74.05,40.68,-73.90,40.89")))
                .thenReturn("""
                        {"results":[{},{"formatted":"Bad","lat":"40.75","lon":-73.98},
                        {"formatted":"Outside","lat":41,"lon":-73.98},
                        {"formatted":"Queens","lat":40.7447,"lon":-73.9485},
                        {"formatted":"Hudson","lat":40.75,"lon":-74.015},
                        {"formatted":" 350 Fifth ","lat":40.75000012,"lon":-73.9800002,"extra":"hidden"},
                        {"formatted":"350 Fifth","lat":40.75,"lon":-73.98}]}
                        """);
        mvc.perform(get(PATH).param("text", " 350 Fifth ").header("Authorization", bearer("CUSTOMER")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].address").value("350 Fifth"))
                .andExpect(jsonPath("$[0].latitude").value(40.75))
                .andExpect(jsonPath("$[0].longitude").value(-73.98))
                .andExpect(jsonPath("$[0].extra").doesNotExist());
    }

    @Test
    void emptyAndOversizedResponses() {
        var rows = json.createArrayNode();
        assertTrue(AutocompleteController.suggestions(rows).isEmpty());
        for (int i = 0; i < 8; i++) {
            rows.addObject().put("formatted", "Stop " + i).put("lat", 40.75).put("lon", -73.98);
        }
        var matches = AutocompleteController.suggestions(rows);
        assertEquals(5, matches.size());
        assertEquals("Stop 4", matches.getLast().address());
    }

    @Test
    void providerAndParsingFailuresAreSanitized() {
        var jwt = Jwt.withTokenValue("customer").header("alg", "RS256").subject("user").build();
        when(client.get(any(), anyMap())).thenReturn("private invalid json", "{}")
                .thenThrow(new GeoapifyClient.Unavailable());
        for (int i = 0; i < 3; i++) {
            var controller = new AutocompleteController(client, json);
            var failure = assertThrows(org.springframework.web.server.ResponseStatusException.class,
                    () -> controller.autocomplete(jwt, "350 Fifth"));
            assertEquals(503, failure.getStatusCode().value());
            assertNull(failure.getCause());
        }
    }

    @Test
    void customerAndGlobalLimitsExpire() {
        var budget = new LookupBudget();
        var now = Instant.EPOCH;
        assertTrue(budget.acquire("a", now));
        assertFalse(budget.acquire("a", now.plusMillis(349)));
        assertTrue(budget.acquire("a", now.plusMillis(350)));
        assertTrue(budget.acquire("b", now.plusMillis(350)));
        assertFalse(budget.acquire("c", now.plusMillis(351)));
        assertTrue(budget.acquire("c", now.plusSeconds(1)));
    }

    @Test
    void rollingDailyLimitReservesCredits() {
        var budget = new LookupBudget();
        for (int i = 0; i < 2000; i++) assertTrue(budget.acquire("a", Instant.ofEpochSecond(i)));
        assertFalse(budget.acquire("a", Instant.ofEpochSecond(86399)));
        assertTrue(budget.acquire("a", Instant.ofEpochSecond(86400)));
    }

    private static final String SHUFFLE = "/api/v1/orders/locations/shuffle";

    @Test
    void shuffleIsCustomerOnlyAndDoesNotCallGeoapify() throws Exception {
        mvc.perform(get(SHUFFLE)).andExpect(status().isUnauthorized());
        for (String role : new String[]{"ADMIN", "DISPATCHER", "TRACKING_SERVICE"}) {
            mvc.perform(get(SHUFFLE).header("Authorization", bearer(role))).andExpect(status().isForbidden());
        }
        var response = mvc.perform(get(SHUFFLE).header("Authorization", bearer("CUSTOMER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pickup.address").isNotEmpty())
                .andExpect(jsonPath("$.delivery.address").isNotEmpty())
                .andReturn().getResponse();
        var pair = json.readValue(response.getContentAsByteArray(), ShuffleController.Pair.class);
        assertNotEquals(pair.pickup().address(), pair.delivery().address());
        assertTrue(ShuffleController.eligible(pair.pickup(), pair.delivery()));
        verifyNoInteractions(client);
    }

    @Test
    void everyShufflePickupHasDistinctChoicesInTheDemoRange() throws Exception {
        try (var input = getClass().getResourceAsStream("/shuffle-addresses.json")) {
            var stops = java.util.List.of(json.readValue(input, ShuffleController.Stop[].class));
            assertEquals(100, stops.size());
            var coordinates = new java.util.HashSet<java.util.List<Double>>();
            for (var pickup : stops) {
                assertTrue(Manhattan.covers(pickup.latitude(), pickup.longitude()));
                assertTrue(coordinates.add(java.util.List.of(pickup.latitude(), pickup.longitude())));
                assertFalse(ShuffleController.eligible(pickup, pickup));
                assertTrue(stops.stream().filter(stop -> ShuffleController.eligible(pickup, stop)).count() >= 3);
            }
        }
    }

    @Test
    void shuffleSkipsVeryShortAndLongTrips() {
        var start = new ShuffleController.Stop("Start", 40.75, -73.98);
        assertFalse(ShuffleController.eligible(start, new ShuffleController.Stop("Near", 40.751, -73.98)));
        assertTrue(ShuffleController.eligible(start, new ShuffleController.Stop("Mid", 40.76, -73.98)));
        assertFalse(ShuffleController.eligible(start, new ShuffleController.Stop("Far", 40.80, -73.98)));
    }

    private static final String REVERSE = "/api/v1/orders/locations/reverse";

    @Test
    void reversePreservesPinAndReturnsOnlyAddressAndBookingCoordinates() throws Exception {
        when(decoder.decode("pin")).thenReturn(Jwt.withTokenValue("pin").header("alg", "RS256")
                .subject("pin-user").claim("role", "CUSTOMER").build());
        when(client.get(GeoapifyClient.Operation.REVERSE, Map.of("lat", "40.7484", "lon", "-73.9857",
                "lang", "en", "limit", "1"))).thenReturn("""
                {"results":[{"formatted":" 350 Fifth Avenue ","lat":40.7485,"lon":-73.9856,"extra":"hidden"}]}
                """);
        mvc.perform(get(REVERSE).param("latitude", "40.74840021").param("longitude", "-73.9856999")
                        .header("Authorization", "Bearer pin"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.address").value("350 Fifth Avenue"))
                .andExpect(jsonPath("$.latitude").value(40.7484))
                .andExpect(jsonPath("$.longitude").value(-73.9857))
                .andExpect(jsonPath("$.extra").doesNotExist());
    }

    @Test
    void reverseRejectsUnauthorizedAndInvalidPinsBeforeProviderCall() throws Exception {
        mvc.perform(get(REVERSE)).andExpect(status().isUnauthorized());
        for (String role : new String[]{"ADMIN", "DISPATCHER", "TRACKING_SERVICE"}) {
            mvc.perform(get(REVERSE).header("Authorization", bearer(role))).andExpect(status().isForbidden());
        }
        String auth = bearer("CUSTOMER");
        mvc.perform(get(REVERSE).header("Authorization", auth)).andExpect(status().isBadRequest());
        for (String lat : new String[]{"bad", "91", "Infinity", "NaN"}) {
            mvc.perform(get(REVERSE).header("Authorization", auth).param("latitude", lat)
                    .param("longitude", "-73.98")).andExpect(status().isBadRequest());
        }
        mvc.perform(get(REVERSE).header("Authorization", auth).param("latitude", "40.7447")
                        .param("longitude", "-73.9485")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("OUTSIDE_MANHATTAN"));
        verifyNoInteractions(client);
    }

    @Test
    void reverseHandlesNoMatchOutsideResultAndProviderFailure() {
        var jwt = Jwt.withTokenValue("pin").header("alg", "RS256").subject("user").build();
        when(client.get(any(), anyMap())).thenReturn("{\"results\":[]}", """
                {"results":[{"formatted":"Queens","lat":40.7447,"lon":-73.9485}]}
                """, "broken").thenThrow(new GeoapifyClient.Unavailable());
        for (int expected : new int[]{404, 404, 503, 503}) {
            var controller = new AutocompleteController(client, json);
            var failure = assertThrows(org.springframework.web.server.ResponseStatusException.class,
                    () -> controller.reverse(jwt, 40.7484, -73.9857));
            assertEquals(expected, failure.getStatusCode().value());
            assertNull(failure.getCause());
        }
    }
}

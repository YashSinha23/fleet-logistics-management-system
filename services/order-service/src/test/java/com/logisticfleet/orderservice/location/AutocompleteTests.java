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
}

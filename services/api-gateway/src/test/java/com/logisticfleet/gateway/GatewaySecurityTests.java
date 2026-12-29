package com.logisticfleet.gateway;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class GatewaySecurityTests {

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @ParameterizedTest
    @ValueSource(strings = {"/api/v1/admin/fleet/access", "/api/v1/admin/fleet",
            "/api/v1/admin/fleet/drivers/00000000-0000-0000-0000-000000000001",
            "/api/v1/admin/fleet/drivers/00000000-0000-0000-0000-000000000001/trip"})
    void adminAccessRejectsAnonymousAndOtherRolesBeforeProxying(String path) throws Exception {
        mvc.perform(get(path)).andExpect(status().isUnauthorized());
        for (String role : new String[]{"CUSTOMER", "DISPATCHER", "TRACKING_SERVICE"}) {
            when(jwtDecoder.decode(role)).thenReturn(Jwt.withTokenValue(role)
                    .header("alg", "RS256").subject("test-user").claim("role", role).build());
            mvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, "Bearer " + role))
                    .andExpect(status().isForbidden());
        }
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({"GET,/api/v1/auth/me", "PATCH,/api/v1/auth/me",
            "GET,/api/v1/orders/locations/autocomplete", "GET,/api/v1/orders/locations/reverse",
            "GET,/api/v1/orders/locations/shuffle", "POST,/api/v1/orders/locations/route-preview",
            "POST,/api/v1/orders/quote"})
    void requiresCustomerBeforeProxying(String method, String path) throws Exception {
        var request = org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request(
                org.springframework.http.HttpMethod.valueOf(method), path);
        mvc.perform(request).andExpect(status().isUnauthorized());
        for (String role : new String[]{"ADMIN", "DISPATCHER", "TRACKING_SERVICE"}) {
            when(jwtDecoder.decode(role)).thenReturn(Jwt.withTokenValue(role)
                    .header("alg", "RS256").subject("test-user").claim("role", role).build());
            mvc.perform(request.header(HttpHeaders.AUTHORIZATION, "Bearer " + role))
                    .andExpect(status().isForbidden());
        }
    }

    @Test
    void authenticatedUserWithoutARoleGetsForbidden() throws Exception {
        String token = "test-token-without-role";
        Jwt decoded = Jwt.withTokenValue(token)
                .header("alg", "RS256")
                .subject("test-user")
                .build();
        when(jwtDecoder.decode(token)).thenReturn(decoded);

        mvc.perform(get("/api/v1/orders/health")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isForbidden());
    }
}

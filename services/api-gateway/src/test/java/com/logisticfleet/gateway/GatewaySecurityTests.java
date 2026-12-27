package com.logisticfleet.gateway;

import org.junit.jupiter.api.Test;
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

    @Test
    void adminAccessRejectsAnonymousAndOtherRolesBeforeProxying() throws Exception {
        String path = "/api/v1/admin/fleet/access";
        mvc.perform(get(path)).andExpect(status().isUnauthorized());
        for (String role : new String[]{"CUSTOMER", "DISPATCHER", "TRACKING_SERVICE"}) {
            when(jwtDecoder.decode(role)).thenReturn(Jwt.withTokenValue(role)
                    .header("alg", "RS256").subject("test-user").claim("role", role).build());
            mvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, "Bearer " + role))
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

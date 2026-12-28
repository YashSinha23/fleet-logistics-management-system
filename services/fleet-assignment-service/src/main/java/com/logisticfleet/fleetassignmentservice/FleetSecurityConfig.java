package com.logisticfleet.fleetassignmentservice;

import jakarta.servlet.DispatcherType;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.authorization.AuthorizationManager;
import org.springframework.security.web.access.intercept.RequestAuthorizationContext;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
@ConditionalOnWebApplication(
        type = ConditionalOnWebApplication.Type.SERVLET
)
public class FleetSecurityConfig {

    @Bean
    SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            @Value("${SIMULATION_CATALOG_KEY:}") String catalogKey
    ) throws Exception {

        AuthorizationManager<RequestAuthorizationContext> simulation = (authentication, context) -> {
            String supplied = context.getRequest().getHeader("X-Simulation-Key");
            return new AuthorizationDecision(!catalogKey.isBlank() && supplied != null
                    && MessageDigest.isEqual(catalogKey.getBytes(StandardCharsets.UTF_8),
                            supplied.getBytes(StandardCharsets.UTF_8)));
        };
        return http
                .csrf(AbstractHttpConfigurer::disable)

                .sessionManagement(session ->
                        session.sessionCreationPolicy(
                                SessionCreationPolicy.STATELESS
                        )
                )

                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.GET, "/api/v1/admin/fleet", "/api/v1/admin/fleet/access",
                                "/api/v1/admin/fleet/drivers/{id}", "/api/v1/admin/fleet/drivers/{id}/trip").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.GET, "/api/v1/orders/{orderId}/driver-candidates").hasRole("CUSTOMER")

                        .dispatcherTypeMatchers(
                                DispatcherType.ERROR
                        ).permitAll()

                        .requestMatchers(
                                HttpMethod.GET,
                                "/actuator/health"
                        ).permitAll()

                        .requestMatchers(
                                HttpMethod.POST,
                                "/api/v1/fleet/assignments"
                        ).hasRole("DISPATCHER")

                        .requestMatchers(HttpMethod.GET, "/internal/v1/simulated-drivers", "/internal/v1/simulated-drivers/active")
                        .access(simulation)
                        .requestMatchers(HttpMethod.POST, "/internal/v1/simulated-drivers/{id}/break")
                        .access(simulation)
                        .requestMatchers(HttpMethod.GET, "/internal/v1/assignments/{id}", "/internal/v1/assignments/active-simulated").hasRole("TRACKING_SERVICE")
                        .anyRequest().denyAll()
                )

                .oauth2ResourceServer(oauth2 ->
                        oauth2.jwt(jwt ->
                                jwt.jwtAuthenticationConverter(
                                        jwtAuthenticationConverter()
                                )
                        )
                )

                .build();
    }

    private JwtAuthenticationConverter jwtAuthenticationConverter() {

        JwtGrantedAuthoritiesConverter roles =
                new JwtGrantedAuthoritiesConverter();

        roles.setAuthoritiesClaimName("role");
        roles.setAuthorityPrefix("ROLE_");

        JwtAuthenticationConverter converter =
                new JwtAuthenticationConverter();

        converter.setJwtGrantedAuthoritiesConverter(roles);

        return converter;
    }
}
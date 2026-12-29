package com.logisticfleet.gateway;

import jakarta.servlet.DispatcherType;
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
class GatewaySecurityConfig {

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        return http
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(session ->
                        session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.POST, "/api/v1/orders/locations/route-preview",
                                "/api/v1/orders/quote").hasRole("CUSTOMER")
                        .requestMatchers(HttpMethod.GET, "/api/v1/orders/locations/autocomplete",
                                "/api/v1/orders/locations/reverse",
                                "/api/v1/orders/locations/shuffle").hasRole("CUSTOMER")
                        .requestMatchers(HttpMethod.GET, "/api/v1/admin/fleet", "/api/v1/admin/fleet/access",
                                "/api/v1/admin/fleet/drivers/{id}", "/api/v1/admin/fleet/drivers/{id}/trip").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.GET, "/api/v1/orders/{orderId}/driver-candidates").hasRole("CUSTOMER")
                        .requestMatchers(HttpMethod.GET, "/api/v1/auth/me").hasRole("CUSTOMER")
                        .requestMatchers(HttpMethod.PATCH, "/api/v1/auth/me").hasRole("CUSTOMER")
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        .requestMatchers(HttpMethod.POST,
                                "/api/v1/auth/register",
                                "/api/v1/auth/login").permitAll()
                        .requestMatchers(HttpMethod.GET,
                                "/.well-known/jwks.json").permitAll()
                        .requestMatchers(HttpMethod.POST,
                                "/api/v1/orders").hasRole("CUSTOMER")
                        .requestMatchers(HttpMethod.GET,
                                "/api/v1/orders/health").hasAnyRole("CUSTOMER", "DISPATCHER", "ADMIN")
                        .requestMatchers(HttpMethod.GET,
                                "/api/v1/orders", "/api/v1/orders/{orderId}",
                                "/api/v1/tracking/{orderId}").hasAnyRole("CUSTOMER", "DISPATCHER")
                        .requestMatchers(HttpMethod.POST,
                                "/api/v1/orders/{orderId}/cancel").hasRole("CUSTOMER")
                        .requestMatchers(HttpMethod.GET, "/api/v1/inbox/notifications").hasRole("CUSTOMER")
                        .requestMatchers(HttpMethod.GET, "/api/v1/inbox/alerts").hasRole("DISPATCHER")
                        .anyRequest().denyAll())
                .oauth2ResourceServer(oauth2 -> oauth2.jwt(jwt ->
                        jwt.jwtAuthenticationConverter(jwtAuthenticationConverter())))
                .build();
    }

    private JwtAuthenticationConverter jwtAuthenticationConverter() {
        JwtGrantedAuthoritiesConverter roles = new JwtGrantedAuthoritiesConverter();
        roles.setAuthoritiesClaimName("role");
        roles.setAuthorityPrefix("ROLE_");

        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(roles);
        return converter;
    }
}

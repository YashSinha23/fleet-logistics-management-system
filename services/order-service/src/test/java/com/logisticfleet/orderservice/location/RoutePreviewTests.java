package com.logisticfleet.orderservice.location;

import com.logisticfleet.orderservice.eta.DeliveryEta;
import com.logisticfleet.orderservice.eta.EtaProperties;
import com.logisticfleet.orderservice.order.BookingStop;
import com.logisticfleet.orderservice.order.Order;
import com.logisticfleet.orderservice.order.Recipient;
import com.logisticfleet.orderservice.pricing.PricingProperties;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@ActiveProfiles("test")
@AutoConfigureMockMvc
class RoutePreviewTests {
    private static final String PATH = "/api/v1/orders/locations/route-preview";
    private static final String REQUEST = """
            {"pickup":{"latitude":40.758,"longitude":-73.98},
             "delivery":{"latitude":40.7484,"longitude":-73.9857}}
            """;
    private static final String OK = """
            {"code":"Ok","waypoints":[{"distance":8,"location":[-73.98,40.758]},
            {"distance":30,"location":[-73.9857,40.7484]}],
            "routes":[{"distance":1467.9,"duration":183.7,"geometry":{"type":"LineString",
            "coordinates":[[-73.98,40.758],[-73.982,40.751],[-73.9857,40.7484]]}}]}
            """;
    private static HttpServer server;
    private static volatile String body;
    private static volatile int statusCode;
    private static volatile String requestUri;
    private static final AtomicInteger calls = new AtomicInteger();
    @Autowired MockMvc mvc;
    @Autowired RoutePreviewController controller;
    @Autowired PricingProperties rates;
    @Autowired EtaProperties timing;
    @MockitoBean JwtDecoder decoder;

    @DynamicPropertySource
    static void routing(DynamicPropertyRegistry registry) throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            try (exchange) {
                calls.incrementAndGet();
                requestUri = exchange.getRequestURI().toString();
                byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(statusCode, bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
        server.start();
        registry.add("osrm.base-url", () -> "http://127.0.0.1:" + server.getAddress().getPort());
        registry.add("osrm.max-snap-meters", () -> "100");
    }

    @AfterAll
    static void shutdown() {
        if (server != null) server.stop(0);
    }

    private ResultActions preview(String role, String payload) throws Exception {
        when(decoder.decode(role)).thenReturn(Jwt.withTokenValue(role).header("alg", "RS256")
                .subject("customer").claim("role", role).build());
        return mvc.perform(post(PATH).header("Authorization", "Bearer " + role)
                .contentType("application/json").content(payload));
    }

    @Test
    void authorizationAndValidationPrecedeRouting() throws Exception {
        int before = calls.get();
        mvc.perform(post(PATH)).andExpect(status().isUnauthorized());
        for (String role : new String[]{"ADMIN", "DISPATCHER", "TRACKING_SERVICE"}) {
            preview(role, REQUEST).andExpect(status().isForbidden());
        }
        preview("CUSTOMER", "{}").andExpect(status().isBadRequest());
        preview("CUSTOMER", REQUEST.replace("40.758", "40.7580001")).andExpect(status().isBadRequest());
        preview("CUSTOMER", REQUEST.replace("-73.98}", "-73.9485}").replace("40.758", "40.7447"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.stop").value("pickup"));
        preview("CUSTOMER", REQUEST.replace("-73.9857", "-73.9485").replace("40.7484", "40.7447"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.stop").value("delivery"));
        preview("CUSTOMER", REQUEST.replace("-73.9857", "-73.980").replace("40.7484", "40.7580"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("IDENTICAL_STOPS"));
        assertEquals(before, calls.get());
    }

    @Test
    void returnsOneRoadLegInGeoJsonOrder() throws Exception {
        body = OK;
        statusCode = 200;
        preview("CUSTOMER", REQUEST).andExpect(status().isOk())
                .andExpect(jsonPath("$.distanceMeters").value(1467.9))
                .andExpect(jsonPath("$.durationSeconds").value(183.7))
                .andExpect(jsonPath("$.geometry.type").value("LineString"))
                .andExpect(jsonPath("$.geometry.coordinates[1][0]").value(-73.982));
        assertEquals("/route/v1/driving/-73.98,40.758;-73.9857,40.7484?overview=full&geometries=geojson", requestUri);
    }

    @ParameterizedTest
    @CsvSource({"400,NoRoute,422,NO_ROUTE", "400,NoSegment,422,NO_ROUTE",
            "200,NoRoute,422,NO_ROUTE", "500,Error,503,ROUTING_UNAVAILABLE"})
    void routingFailures(int upstream, String code, int expected, String reason) throws Exception {
        statusCode = upstream;
        body = "{\"code\":\"" + code + "\"}";
        preview("CUSTOMER", REQUEST).andExpect(status().is(expected)).andExpect(jsonPath("$.code").value(reason));
    }

    @Test
    void rejectsUnreachableAndMalformedResponses() throws Exception {
        statusCode = 200;
        body = OK.replace("30,", "101,");
        preview("CUSTOMER", REQUEST).andExpect(status().is(422)).andExpect(jsonPath("$.stop").value("delivery"));
        body = OK.replace("-73.98,40.758", "-73.9485,40.7447");
        preview("CUSTOMER", REQUEST).andExpect(status().is(422)).andExpect(jsonPath("$.stop").value("pickup"));
        for (String invalid : new String[]{"broken", "{}", OK.replace("LineString", "Polygon"),
                OK.replace("1467.9", "-1"), OK.replace("-73.982", "999")}) {
            body = invalid;
            preview("CUSTOMER", REQUEST).andExpect(status().isServiceUnavailable())
                    .andExpect(jsonPath("$.code").value("ROUTING_UNAVAILABLE"));
        }
    }

    @Test
    void priceAndEtaShareOneValidatedRoadLeg() throws Exception {
        statusCode = 200;
        body = OK;
        var request = tools.jackson.databind.json.JsonMapper.builder().build()
                .readValue(REQUEST, RoutePreviewController.Request.class);
        int before = calls.get();
        var route = controller.preview(request);
        var charge = route.charge(new PricingProperties(500, 200));
        assertEquals(182, charge.distanceFeeCents());
        assertEquals(682L, charge.totalCents());
        var defaults = new EtaProperties(180, 120, 360, 30, 90, 60, 90);
        assertEquals(new DeliveryEta(334, 964), route.initialEta(defaults));
        assertEquals(before + 1, calls.get());

        statusCode = 400;
        body = "{\"code\":\"NoRoute\"}";
        var failure = assertThrows(RoutePreviewController.PreviewFailure.class,
                () -> controller.preview(request).charge(rates));
        assertEquals("NO_ROUTE", failure.getMessage());
        var etaFailure = assertThrows(RoutePreviewController.PreviewFailure.class,
                () -> controller.preview(request).initialEta(timing));
        assertEquals("NO_ROUTE", etaFailure.getMessage());
    }

    @Test
    void quoteUsesTheSameRouteForTimingAndPricing() throws Exception {
        statusCode = 200;
        body = OK;
        String url = Boolean.getBoolean("fleet.liveOsrm") ? "http://127.0.0.1:5000"
                : "http://127.0.0.1:" + server.getAddress().getPort();
        var service = new QuoteService(new PreviewRouter(url, 100), rates, timing);
        var request = tools.jackson.databind.json.JsonMapper.builder().build()
                .readValue(REQUEST, RoutePreviewController.Request.class);
        var quote = service.calculate("Alex Rivera", Recipient.SELF,
                stop("Midtown", request.pickup()), stop("Empire State Building", request.delivery()));
        assertEquals("Alex Rivera", quote.recipient().fullName());
        assertEquals(DeliveryEta.estimate(quote.durationSeconds(), timing), quote.eta());
        assertEquals(com.logisticfleet.orderservice.pricing.RoadCharge.calculate(quote.distanceMeters(), rates)
                .totalCents(), quote.pricing().totalCents());
        System.out.printf("Quote check %s %.1f m %.1f s %d cents %d-%d seconds%n", url, quote.distanceMeters(),
                quote.durationSeconds(), quote.pricing().totalCents(), quote.eta().minimumSeconds(),
                quote.eta().maximumSeconds());
    }

    private static BookingStop stop(String address, RoutePreviewController.Point point) {
        return new BookingStop(new Order.Location(address, point.latitude(), point.longitude()), null, null);
    }

    @Test
    void localRouteWhenRequestedOtherwiseUseFixture() throws Exception {
        statusCode = 200;
        body = OK;
        String url = Boolean.getBoolean("fleet.liveOsrm") ? "http://127.0.0.1:5000"
                : "http://127.0.0.1:" + server.getAddress().getPort();
        var controller = new RoutePreviewController(new PreviewRouter(url, 100));
        var request = tools.jackson.databind.json.JsonMapper.builder().build()
                .readValue(REQUEST, RoutePreviewController.Request.class);
        var route = controller.preview(request);
        assertTrue(route.distanceMeters() > 0 && route.durationSeconds() > 0);
        assertTrue(route.geometry().coordinates().size() >= 3);
        var charge = route.charge(rates);
        assertEquals(rates.baseFeeCents(), charge.baseFeeCents());
        assertEquals(rates.rateCentsPerMile(), charge.rateCentsPerMile());
        var eta = route.initialEta(timing);
        assertTrue(eta.minimumSeconds() >= route.durationSeconds());
        assertTrue(eta.maximumSeconds() >= eta.minimumSeconds());
        System.out.printf("Initial ETA %d-%d seconds (%d-%d minutes)%n", eta.minimumSeconds(),
                eta.maximumSeconds(), eta.minimumMinutes(), eta.maximumMinutes());
        System.out.printf("Road charge %d cents for %.1f meters%n", charge.totalCents(), route.distanceMeters());
        System.out.printf("Route check %s %.1f m %.1f s %d points%n", url, route.distanceMeters(),
                route.durationSeconds(), route.geometry().coordinates().size());
    }
}

package com.logisticfleet.orderservice.location;

import com.logisticfleet.orderservice.eta.DeliveryEta;
import com.logisticfleet.orderservice.eta.EtaProperties;
import com.logisticfleet.orderservice.location.RoutePreviewController.Point;
import com.logisticfleet.orderservice.location.RoutePreviewController.PreviewFailure;
import com.logisticfleet.orderservice.order.BookingStop;
import com.logisticfleet.orderservice.order.Recipient;
import com.logisticfleet.orderservice.pricing.PricingProperties;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;

@Service
public class QuoteService {
    private final PreviewRouter router;
    private final PricingProperties rates;
    private final EtaProperties timing;

    QuoteService(PreviewRouter router, PricingProperties rates, EtaProperties timing) {
        this.router = router;
        this.rates = rates;
        this.timing = timing;
    }

    public record Stop(String address, BigDecimal latitude, BigDecimal longitude, String unit, String instructions) {
        static Stop from(BookingStop stop) {
            var location = stop.location();
            return new Stop(location.address(), location.latitude(), location.longitude(), stop.unit(), stop.instructions());
        }

        Point point() {
            return new Point(latitude, longitude);
        }
    }

    public record RecipientSummary(String type, String fullName) {}
    public record Pricing(String currency, int baseFeeCents, int rateCentsPerMile, int distanceFeeCents, long totalCents) {}
    public record Quote(String senderFullName, RecipientSummary recipient, Stop pickup, Stop delivery,
                        double distanceMeters, double durationSeconds, Pricing pricing, DeliveryEta eta) {}

    public Quote calculate(String senderName, Recipient recipient, BookingStop from, BookingStop to) {
        Stop pickup = Stop.from(from);
        Stop delivery = Stop.from(to);
        var route = router.route(pickup.point(), delivery.point());
        String name = recipient.type().equals("SELF") ? senderName : recipient.fullName();
        try {
            var charge = route.charge(rates);
            var pricing = new Pricing("USD", charge.baseFeeCents(), charge.rateCentsPerMile(),
                    charge.distanceFeeCents(), charge.totalCents());
            return new Quote(senderName, new RecipientSummary(recipient.type(), name), pickup, delivery,
                    route.distanceMeters(), route.durationSeconds(), pricing, route.initialEta(timing));
        } catch (ArithmeticException | IllegalArgumentException invalidMetrics) {
            throw new PreviewFailure(HttpStatus.SERVICE_UNAVAILABLE, "QUOTE_UNAVAILABLE", null);
        }
    }
}

package com.logisticfleet.orderservice.location;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;

@RestController
class RoutePreviewController {
    record Point(@NotNull @Digits(integer = 3, fraction = 6) BigDecimal latitude,
                 @NotNull @Digits(integer = 3, fraction = 6) BigDecimal longitude) {
        String osrm() {
            return longitude.toPlainString() + "," + latitude.toPlainString();
        }

        void validate(String stop) {
            if (!Manhattan.covers(latitude.doubleValue(), longitude.doubleValue())) {
                throw new PreviewFailure(HttpStatus.BAD_REQUEST, "OUTSIDE_MANHATTAN", stop);
            }
        }
    }

    record Request(@Valid @NotNull Point pickup, @Valid @NotNull Point delivery) {}

    private final PreviewRouter router;

    RoutePreviewController(PreviewRouter router) {
        this.router = router;
    }

    @PostMapping("/api/v1/orders/locations/route-preview")
    PreviewRouter.Preview preview(@Valid @RequestBody Request request) {
        Point pickup = request.pickup();
        Point delivery = request.delivery();
        pickup.validate("pickup");
        delivery.validate("delivery");
        if (pickup.latitude.compareTo(delivery.latitude) == 0
                && pickup.longitude.compareTo(delivery.longitude) == 0) {
            throw new PreviewFailure(HttpStatus.BAD_REQUEST, "IDENTICAL_STOPS", null);
        }
        return router.route(pickup, delivery);
    }

    @ExceptionHandler(PreviewFailure.class)
    ProblemDetail failure(PreviewFailure error) {
        var problem = ProblemDetail.forStatus(error.status);
        problem.setProperty("code", error.getMessage());
        if (error.stop != null) problem.setProperty("stop", error.stop);
        return problem;
    }

    static final class PreviewFailure extends RuntimeException {
        final HttpStatus status;
        final String stop;

        PreviewFailure(HttpStatus status, String code, String stop) {
            super(code);
            this.status = status;
            this.stop = stop;
        }
    }
}

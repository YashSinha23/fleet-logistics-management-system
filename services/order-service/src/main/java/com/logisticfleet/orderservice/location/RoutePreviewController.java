package com.logisticfleet.orderservice.location;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.HttpStatus;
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
        return router.route(request.pickup(), request.delivery());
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

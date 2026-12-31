package com.logisticfleet.orderservice.order;

import com.logisticfleet.orderservice.location.QuoteService;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.UUID;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;
import java.util.Optional;

@RestController
@RequestMapping("/api/v1/orders")
public class OrderController {

    private final QuoteService quotes;
    private final BookingProfileCheck profiles;
    private final OrderRepository orders;
    private final OrderCreationService orderCreation;
    private final OrderCancellationService orderCancellation;

    public OrderController(
            QuoteService quotes, BookingProfileCheck profiles,
            OrderRepository orders, OrderCreationService orderCreation, OrderCancellationService orderCancellation
    ) {
        this.quotes = quotes;
        this.profiles = profiles;
        this.orders = orders;
        this.orderCreation = orderCreation;
        this.orderCancellation = orderCancellation;
    }

    private record Draft(UUID customerId, BookingStop pickup, BookingStop delivery, String senderName) {}

    private Draft validateDraft(Jwt token, CreateOrderRequest request) {
        UUID customerId = customerIdFrom(token);
        BookingStop pickup = request.pickup().toStop();
        BookingStop delivery = request.delivery().toStop();
        String senderName = profiles.requireSenderName(customerId, token.getTokenValue());
        return new Draft(customerId, pickup, delivery, senderName);
    }

    @PostMapping("/quote")
    public ResponseEntity<QuoteService.Quote> quote(
            @AuthenticationPrincipal Jwt token,
            @Valid @RequestBody CreateOrderRequest request
    ) {
        var draft = validateDraft(token, request);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(quotes.calculate(draft.senderName(), request.recipient(), draft.pickup(), draft.delivery()));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public OrderResponse create(
            @AuthenticationPrincipal Jwt token,
            @Valid @RequestBody CreateOrderRequest request
    ) {
        var draft = validateDraft(token, request);
        // Resolve the route before opening the write transaction. Never trust browser totals.
        var quote = quotes.calculate(draft.senderName(), request.recipient(), draft.pickup(), draft.delivery());
        Order saved = orderCreation.create(draft.customerId(), draft.pickup(), draft.delivery(),
                draft.senderName(), request.recipient(), quote);

        return toResponse(saved);
    }

    @ExceptionHandler(BookingStop.InvalidDetails.class)
    ProblemDetail invalidDetails() {
        var problem = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST,
                "Use a single-line unit of up to 100 characters and instructions of up to 500 characters.");
        problem.setProperty("code", "INVALID_STOP_DETAILS");
        return problem;
    }

    @ExceptionHandler(OrderCreationService.OutsideManhattan.class)
    ProblemDetail outsideManhattan(OrderCreationService.OutsideManhattan failure) {
        var problem = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST,
                "Choose a " + failure.stop + " location in Manhattan.");
        problem.setProperty("code", "OUTSIDE_MANHATTAN");
        problem.setProperty("stop", failure.stop);
        return problem;
    }

    @ExceptionHandler(BookingProfileCheck.IncompleteProfile.class)
    ProblemDetail incompleteProfile() {
        var problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT,
                "Add your full name before booking a delivery.");
        problem.setProperty("code", "PROFILE_INCOMPLETE");
        return problem;
    }

    private UUID customerIdFrom(Jwt token) {
        String subject = token.getSubject();
        if (subject == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Missing customer identity");
        }
        try {
            return UUID.fromString(subject);
        } catch (IllegalArgumentException ex) {
            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED, "Invalid customer identity", ex);
        }
    }

    @GetMapping("/{orderId}")
    public OrderResponse get(
            @AuthenticationPrincipal Jwt token,
            @PathVariable("orderId") UUID orderId
    ) {
        Optional<Order> found = isDispatcher(token)
                ? orders.findById(orderId)
                : orders.findForCustomer(orderId, customerIdFrom(token));

        return found.map(OrderController::toResponse)
                .orElseThrow(() ->
                        new ResponseStatusException(HttpStatus.NOT_FOUND, "Order not found"));
    }

    @GetMapping
    public List<OrderResponse> list(
            @AuthenticationPrincipal Jwt token,
            @RequestParam(name = "status", required = false) Order.Status status,
            @RequestParam(name = "page", defaultValue = "0") @Min(0) int page,
            @RequestParam(name = "size", defaultValue = "20") @Min(1) @Max(100) int size
    ) {
        return orders.listVisibleTo(
                        customerIdFrom(token), isDispatcher(token), status, size, (long) page * size)
                .stream()
                .map(OrderController::toResponse)
                .toList();
    }

    @PostMapping("/{orderId}/cancel")
    public OrderResponse cancel(
            @AuthenticationPrincipal Jwt token,
            @PathVariable("orderId") UUID orderId
    ) {
        UUID customerId = customerIdFrom(token);
        Optional<Order> cancelled = orderCancellation.cancelPending(orderId, customerId);

        if (cancelled.isPresent()) {
            return toResponse(cancelled.get());
        }

        Order current = orders.findForCustomer(orderId, customerId)
                .orElseThrow(() ->
                        new ResponseStatusException(HttpStatus.NOT_FOUND, "Order not found"));

        if (current.status() == Order.Status.CANCELLED) {
            return toResponse(current);
        }

        throw new ResponseStatusException(
                HttpStatus.CONFLICT, "Only pending orders can be cancelled");
    }

    private boolean isDispatcher(Jwt token) {
        return "DISPATCHER".equals(token.getClaimAsString("role"));
    }

    private static OrderResponse toResponse(Order order) {
        return new OrderResponse(order.id(), order.pickup(), order.delivery(),
                order.status(), order.createdAt(), order.updatedAt());
    }

    public record OrderResponse(
            UUID id,
            Order.Location pickup,
            Order.Location delivery,
            Order.Status status,
            Instant createdAt,
            Instant updatedAt
    ) {}
}

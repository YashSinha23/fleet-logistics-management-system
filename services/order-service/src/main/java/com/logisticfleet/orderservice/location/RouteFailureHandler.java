package com.logisticfleet.orderservice.location;

import com.logisticfleet.orderservice.location.RoutePreviewController.PreviewFailure;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
class RouteFailureHandler {
    @ExceptionHandler(PreviewFailure.class)
    ProblemDetail failure(PreviewFailure error) {
        var problem = ProblemDetail.forStatus(error.status);
        problem.setProperty("code", error.getMessage());
        if (error.stop != null) problem.setProperty("stop", error.stop);
        return problem;
    }
}

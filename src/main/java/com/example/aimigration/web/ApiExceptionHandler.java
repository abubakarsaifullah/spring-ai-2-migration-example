package com.example.aimigration.web;

import com.example.aimigration.assistant.InvalidModelOutputException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ContentFilteredException;
import org.springframework.ai.model.tool.ToolCallLimitExceededException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Model failures get a stable shape without provider details. Request validation
 * errors (400) are rendered by Spring MVC because spring.mvc.problemdetails.enabled=true.
 */
@RestControllerAdvice
public class ApiExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

    @ExceptionHandler(InvalidModelOutputException.class)
    ProblemDetail invalidOutput(InvalidModelOutputException exception) {
        log.warn("Rejected model output: {}", exception.getMessage());
        return problem(HttpStatus.BAD_GATEWAY, "Invalid model output",
                "The AI provider returned a response that failed validation");
    }

    @ExceptionHandler(ToolCallLimitExceededException.class)
    ProblemDetail toolLimit(ToolCallLimitExceededException exception) {
        log.warn("Tool call limit reached for {} (limit {})", exception.getToolName(), exception.getLimit());
        return problem(HttpStatus.BAD_GATEWAY, "Tool budget exhausted",
                "The assistant could not finish within its tool-call budget");
    }

    @ExceptionHandler(ContentFilteredException.class)
    ProblemDetail filtered(ContentFilteredException exception) {
        log.info("Provider filtered a response, finish reason {}", exception.getFinishReason());
        return problem(HttpStatus.UNPROCESSABLE_CONTENT, "Response filtered",
                "The request could not be answered");
    }

    private static ProblemDetail problem(HttpStatus status, String title, String detail) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setTitle(title);
        return problem;
    }
}

package com.taskflow.common;

import com.taskflow.project.ProjectNameTakenException;
import com.taskflow.project.ProjectNotFoundException;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import java.math.BigInteger;
import java.util.List;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AuthenticationServiceException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/** Turns every error into the same problem format. The base class covers Spring's own exceptions, such as bad JSON. */
@RestControllerAdvice
public class ApiExceptionHandler extends ResponseEntityExceptionHandler {

    record FieldProblem(
            @Schema(requiredMode = RequiredMode.REQUIRED) String field,
            @Schema(requiredMode = RequiredMode.REQUIRED) String message) {}

    /** Describes the error body in the OpenAPI document only. The handlers build a {@link ProblemDetail}. */
    public record Problem(
            String type,
            @Schema(requiredMode = RequiredMode.REQUIRED) String title,
            // BigInteger, because int would add a format that the contract does not have.
            @Schema(requiredMode = RequiredMode.REQUIRED) BigInteger status,
            @Schema(requiredMode = RequiredMode.REQUIRED) String detail,
            String instance,
            @Schema(description = "Present when the problem belongs to specific fields") List<FieldProblem> errors) {}

    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(
            MethodArgumentNotValidException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        List<FieldProblem> errors = ex.getFieldErrors().stream()
                .map(error -> new FieldProblem(error.getField(), error.getDefaultMessage()))
                .toList();
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, "The request is not valid.");
        problem.setProperty("errors", errors);
        return handleExceptionInternal(ex, problem, headers, status, request);
    }

    @ExceptionHandler(ProjectNameTakenException.class)
    ResponseEntity<Object> handleNameTaken(ProjectNameTakenException ex, WebRequest request) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, "Name is already in use.");
        problem.setProperty("errors", List.of(new FieldProblem("name", "Name is already in use")));
        return handleExceptionInternal(ex, problem, new HttpHeaders(), HttpStatus.CONFLICT, request);
    }

    @ExceptionHandler(ProjectNotFoundException.class)
    ResponseEntity<Object> handleNotFound(ProjectNotFoundException ex, WebRequest request) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, "This project no longer exists.");
        return handleExceptionInternal(ex, problem, new HttpHeaders(), HttpStatus.NOT_FOUND, request);
    }

    /** No token, or one that is not valid. SecurityConfig sends these errors here. */
    @ApiResponse(
            responseCode = "401",
            description = "The access token is missing or not valid",
            content = @Content(
                    mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                    schema = @Schema(implementation = Problem.class)))
    @ExceptionHandler(AuthenticationException.class)
    ResponseEntity<Object> handleUnauthenticated(AuthenticationException ex, WebRequest request) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.UNAUTHORIZED, "Please sign in again.");
        return handleExceptionInternal(ex, problem, new HttpHeaders(), HttpStatus.UNAUTHORIZED, request);
    }

    @ApiResponse(
            responseCode = "500",
            description = "Something failed on the server; no internal details are given",
            content = @Content(
                    mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                    schema = @Schema(implementation = Problem.class)))
    // The second one means that the token could not be checked, for example because the login server is down.
    @ExceptionHandler({Exception.class, AuthenticationServiceException.class})
    ResponseEntity<Object> handleUnexpected(Exception ex, WebRequest request) {
        return handleExceptionInternal(ex, null, new HttpHeaders(), HttpStatus.INTERNAL_SERVER_ERROR, request);
    }

    /** Every error passes through here, so server errors are logged and hidden whether or not Spring raised them. */
    @Override
    protected ResponseEntity<Object> handleExceptionInternal(
            Exception ex, Object body, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        if (status.is5xxServerError()) {
            logger.error("Unexpected error: " + request.getDescription(false), ex);
            body = ProblemDetail.forStatusAndDetail(status, "Something went wrong. Please try again.");
        }
        return super.handleExceptionInternal(ex, body, headers, status, request);
    }
}

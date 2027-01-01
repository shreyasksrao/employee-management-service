package com.shreyasks.employeemanagement.exception;

import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpMediaTypeNotAcceptableException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.servlet.NoHandlerFoundException;
import org.springframework.web.servlet.resource.NoResourceFoundException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@RestControllerAdvice
@Slf4j
public class GlobalExceptionHandler {

  @ExceptionHandler(ApiException.class)
  ResponseEntity<ApiErrorResponse> api(ApiException error) {
    log.debug("api_error_handled code={} status={}", error.getCode(), error.getStatus());
    return response(
        error.getStatus(),
        new ApiErrorResponse(
            new ApiErrorResponse.Error(
                error.getCode(), error.getMessage(), error.getDescription(), List.of())));
  }

  @ExceptionHandler(MethodArgumentNotValidException.class)
  ResponseEntity<ApiErrorResponse> validation(MethodArgumentNotValidException error) {
    List<String> details =
        error.getBindingResult().getFieldErrors().stream()
            .map(fieldError -> fieldError.getField() + ": " + fieldError.getDefaultMessage())
            .toList();
    log.debug("api_validation_failed fieldErrorCount={}", details.size());
    return response(
        ApiErrorCode.VALIDATION_FAILED,
        "Request validation failed.",
        details);
  }

  @ExceptionHandler(HttpMessageNotReadableException.class)
  ResponseEntity<ApiErrorResponse> unreadableBody(HttpMessageNotReadableException error) {
    return response(
        ApiErrorCode.VALIDATION_FAILED,
        "Request body must be valid JSON and satisfy the request schema.");
  }

  @ExceptionHandler(IllegalArgumentException.class)
  ResponseEntity<ApiErrorResponse> illegalArgument(IllegalArgumentException error) {
    return response(ApiErrorCode.VALIDATION_FAILED);
  }

  @ExceptionHandler(MethodArgumentTypeMismatchException.class)
  ResponseEntity<ApiErrorResponse> typeMismatch(MethodArgumentTypeMismatchException error) {
    String detail = "Parameter '" + error.getName() + "' has an invalid value.";
    if (error.getRequiredType() != null) {
      detail += " Expected " + error.getRequiredType().getSimpleName() + ".";
    }
    return response(ApiErrorCode.INVALID_QUERY_PARAMETER, detail);
  }

  @ExceptionHandler(MissingServletRequestParameterException.class)
  ResponseEntity<ApiErrorResponse> missingParameter(MissingServletRequestParameterException error) {
    return response(
        ApiErrorCode.INVALID_QUERY_PARAMETER,
        "Required parameter '" + error.getParameterName() + "' is missing.");
  }

  @ExceptionHandler(MissingRequestHeaderException.class)
  ResponseEntity<ApiErrorResponse> missingHeader(MissingRequestHeaderException error) {
    return response(
        ApiErrorCode.VALIDATION_FAILED,
        "Required request header '" + error.getHeaderName() + "' is missing.");
  }

  @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
  ResponseEntity<ApiErrorResponse> methodNotAllowed(HttpRequestMethodNotSupportedException error) {
    return response(ApiErrorCode.METHOD_NOT_ALLOWED);
  }

  @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
  ResponseEntity<ApiErrorResponse> unsupportedMediaType(HttpMediaTypeNotSupportedException error) {
    return response(ApiErrorCode.UNSUPPORTED_MEDIA_TYPE);
  }

  @ExceptionHandler(HttpMediaTypeNotAcceptableException.class)
  ResponseEntity<ApiErrorResponse> notAcceptable(HttpMediaTypeNotAcceptableException error) {
    return response(ApiErrorCode.NOT_ACCEPTABLE);
  }

  @ExceptionHandler({NoHandlerFoundException.class, NoResourceFoundException.class})
  ResponseEntity<ApiErrorResponse> notFound(Exception error) {
    return response(ApiErrorCode.NOT_FOUND);
  }

  @ExceptionHandler(DataIntegrityViolationException.class)
  ResponseEntity<ApiErrorResponse> conflict(DataIntegrityViolationException error) {
    log.warn("Database constraint rejected request");
    return response(ApiErrorCode.CONFLICT);
  }

  @ExceptionHandler(Exception.class)
  ResponseEntity<ApiErrorResponse> unexpected(Exception error) {
    log.error("Unhandled employee service error", error);
    return response(ApiErrorCode.INTERNAL_ERROR);
  }

  private ResponseEntity<ApiErrorResponse> response(ApiErrorCode code) {
    return response(code, code.description(), List.of());
  }

  private ResponseEntity<ApiErrorResponse> response(ApiErrorCode code, String message) {
    return response(code, message, List.of());
  }

  private ResponseEntity<ApiErrorResponse> response(
      ApiErrorCode code, String message, List<String> details) {
    return response(code.status(), ApiErrorResponse.of(code, message, details));
  }

  private ResponseEntity<ApiErrorResponse> response(int status, ApiErrorResponse body) {
    return ResponseEntity.status(status).body(body);
  }
}

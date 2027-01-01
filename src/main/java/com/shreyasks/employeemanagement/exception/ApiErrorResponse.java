package com.shreyasks.employeemanagement.exception;

import java.util.List;

/** Stable error envelope shared by the REST exception handler and authentication filter. */
public record ApiErrorResponse(Error error) {

  public static ApiErrorResponse of(ApiErrorCode code, String message) {
    return of(code, message, List.of());
  }

  public static ApiErrorResponse of(ApiErrorCode code, String message, List<String> details) {
    return new ApiErrorResponse(
        new Error(code.code(), message, code.description(), details == null ? List.of() : details));
  }

  public record Error(String code, String message, String description, List<String> details) {}
}

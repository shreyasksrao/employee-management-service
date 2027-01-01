package com.shreyasks.employeemanagement.exception;

public final class DomainErrors {

  private DomainErrors() {}

  public static ApiException notFound(String message) {
    return new ApiException(ApiErrorCode.NOT_FOUND, message);
  }

  public static ApiException employeeNotFound() {
    return new ApiException(ApiErrorCode.EMPLOYEE_NOT_FOUND);
  }

  public static ApiException of(ApiErrorCode code) {
    return new ApiException(code);
  }

  public static ApiException invalidEmployeeId() {
    return new ApiException(ApiErrorCode.INVALID_EMPLOYEE_ID);
  }

  public static ApiException invalidQuery(String message) {
    return new ApiException(ApiErrorCode.INVALID_QUERY_PARAMETER, message);
  }

  public static ApiException validation(String message) {
    return new ApiException(ApiErrorCode.VALIDATION_FAILED, message);
  }

  public static ApiException employeeConflict() {
    return new ApiException(ApiErrorCode.EMPLOYEE_CONFLICT);
  }

  public static ApiException staleEmployeeRecord() {
    return new ApiException(ApiErrorCode.STALE_EMPLOYEE_RECORD);
  }

  public static ApiException invalidManagerHierarchy() {
    return new ApiException(ApiErrorCode.INVALID_MANAGER_ASSIGNMENT);
  }

  public static ApiException invalidReference() {
    return new ApiException(ApiErrorCode.INVALID_EMPLOYEE_REFERENCE);
  }

  public static ApiException feedbackRequestNotFound() {
    return new ApiException(ApiErrorCode.FEEDBACK_REQUEST_NOT_FOUND);
  }

  public static ApiException feedbackRequestConflict() {
    return new ApiException(ApiErrorCode.FEEDBACK_REQUEST_CONFLICT);
  }
}

package com.shreyasks.employeemanagement.exception;

import lombok.Getter;

@Getter
public class ApiException extends RuntimeException {

  private final int status;

  private final String code;

  private final String description;

  public ApiException(ApiErrorCode errorCode) {
    this(errorCode, errorCode.description());
  }

  public ApiException(ApiErrorCode errorCode, String message) {
    super(message);
    this.status = errorCode.status();
    this.code = errorCode.code();
    this.description = errorCode.description();
  }
}

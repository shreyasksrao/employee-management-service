package com.shreyasks.employeemanagement.http;

import com.shreyasks.employeemanagement.exception.ApiErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import lombok.Getter;

/**
 * Establishes who is calling. What the caller may do is decided by {@link InternalApiKeyFilter}.
 */
interface CallerAuthenticator {

  Caller authenticate(HttpServletRequest request) throws RejectedException;

  /** The caller could not be established; the message is safe to return to them. */
  @Getter
  final class RejectedException extends Exception {
    private final ApiErrorCode code;

    /** Value of the {@code WWW-Authenticate} response header, or null for none. */
    private final String challenge;

    RejectedException(ApiErrorCode code, String message, String challenge) {
      super(message);
      this.code = code;
      this.challenge = challenge;
    }
  }
}

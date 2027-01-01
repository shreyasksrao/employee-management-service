package com.shreyasks.employeemanagement.http;

import com.shreyasks.employeemanagement.exception.ApiErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;

/** Trusts the identity headers of a gateway that holds the internal API key. */
final class GatewayCallerAuthenticator implements CallerAuthenticator {
  private final String expected;

  GatewayCallerAuthenticator(String expected) {
    this.expected = expected;
  }

  @Override
  public Caller authenticate(HttpServletRequest request) throws RejectedException {
    String key = request.getHeader("X-Internal-API-Key");
    byte[] provided = key == null ? new byte[0] : key.getBytes(StandardCharsets.UTF_8);
    if (expected.isBlank()
        || !MessageDigest.isEqual(provided, expected.getBytes(StandardCharsets.UTF_8))) {
      throw new RejectedException(
          ApiErrorCode.UNAUTHORIZED, "Authentication through the BFF is required.", null);
    }
    String subject = request.getHeader("X-Authenticated-Subject");
    if (subject == null || subject.isBlank()) {
      throw new RejectedException(
          ApiErrorCode.UNAUTHORIZED, "An authenticated identity is required.", null);
    }
    String roles = request.getHeader("X-Authenticated-Roles");
    return new Caller(subject, roles == null ? List.of() : List.of(roles.split(",")));
  }
}

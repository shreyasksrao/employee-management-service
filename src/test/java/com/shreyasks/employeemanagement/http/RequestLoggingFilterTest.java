package com.shreyasks.employeemanagement.http;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class RequestLoggingFilterTest {
  private final RequestLoggingFilter filter = new RequestLoggingFilter();

  @Test
  void preservesSafeRequestIdAndRestoresMdc() throws Exception {
    MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/employees/me");
    request.addHeader("X-Request-ID", "edge-123");
    MockHttpServletResponse response = new MockHttpServletResponse();

    filter.doFilter(
        request, response, (req, res) -> assertEquals("edge-123", MDC.get("requestId")));

    assertEquals("edge-123", response.getHeader("X-Request-ID"));
    assertEquals(200, response.getStatus());
    assertNull(MDC.get("requestId"));
  }

  @Test
  void replacesInvalidRequestIdAndLogsUnhandledFailureAsServerError() {
    MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/employees");
    request.addHeader("X-Request-ID", "bad request id");
    MockHttpServletResponse response = new MockHttpServletResponse();

    assertThrows(
        IOException.class,
        () ->
            filter.doFilter(
                request,
                response,
                (req, res) -> {
                  throw new IOException("upstream details are not logged");
                }));

    String responseId = response.getHeader("X-Request-ID").toString();
    assertNotEquals("bad request id", responseId);
    assertEquals(500, response.getStatus());
    assertNull(MDC.get("requestId"));
  }
}

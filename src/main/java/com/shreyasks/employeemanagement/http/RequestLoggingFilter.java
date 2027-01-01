package com.shreyasks.employeemanagement.http;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.UUID;
import java.util.regex.Pattern;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Slf4j
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public final class RequestLoggingFilter extends OncePerRequestFilter {
  private static final Pattern SAFE_REQUEST_ID = Pattern.compile("[A-Za-z0-9][A-Za-z0-9._-]{0,63}");

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws ServletException, IOException {
    String suppliedId = request.getHeader("X-Request-ID");
    String requestId =
        suppliedId != null && SAFE_REQUEST_ID.matcher(suppliedId).matches()
            ? suppliedId
            : UUID.randomUUID().toString();
    String previousRequestId = MDC.get("requestId");
    MDC.put("requestId", requestId);
    response.setHeader("X-Request-ID", requestId);
    long started = System.nanoTime();
    String failureType = null;
    try {
      chain.doFilter(request, response);
    } catch (IOException | ServletException | RuntimeException failure) {
      failureType = failure.getClass().getSimpleName();
      if (!response.isCommitted()) {
        response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
      }
      throw failure;
    } finally {
      int status = response.getStatus();
      long durationMs = (System.nanoTime() - started) / 1_000_000;
      String path = request.getRequestURI().replaceAll("[\\r\\n]", "_");
      boolean successfulHealthProbe =
          status < 400
              && (path.equals("/healthz")
                  || path.equals("/readyz")
                  || path.equals("/livez")
                  || path.equals("/actuator/prometheus")
                  || path.startsWith("/actuator/health"));
      if (status >= 500 || failureType != null) {
        log.error(
            "http_request method={} path={} status={} durationMs={} exceptionType={}",
            request.getMethod(),
            path,
            status,
            durationMs,
            failureType == null ? "none" : failureType);
      } else if (status >= 400) {
        log.warn(
            "http_request method={} path={} status={} durationMs={}",
            request.getMethod(),
            path,
            status,
            durationMs);
      } else if (!successfulHealthProbe) {
        log.info(
            "http_request method={} path={} status={} durationMs={}",
            request.getMethod(),
            path,
            status,
            durationMs);
      }
      if (previousRequestId == null) {
        MDC.remove("requestId");
      } else {
        MDC.put("requestId", previousRequestId);
      }
    }
  }
}

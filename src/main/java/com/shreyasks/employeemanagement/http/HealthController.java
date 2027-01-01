package com.shreyasks.employeemanagement.http;

import java.time.Instant;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class HealthController {

  private final Instant startedAt = Instant.now();

  @GetMapping("/healthz")
  public Map<String, Object> health() {
    return Map.of("status", "ok", "startedAt", startedAt);
  }
}

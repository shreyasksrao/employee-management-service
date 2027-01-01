package com.shreyasks.employeemanagement.configuration;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/configuration")
@RequiredArgsConstructor
@Slf4j
public class ConfigurationController {

  private final PlatformConfiguration configuration;

  @GetMapping
  public PlatformConfiguration get() {
    log.debug("Serving public platform configuration");
    return configuration;
  }
}

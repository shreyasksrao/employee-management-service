package com.shreyasks.employeemanagement.http;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Selects the single way callers are authenticated; the two modes are never combined. */
@Configuration(proxyBeanMethods = false)
@Slf4j
class CallerAuthenticationConfiguration {

  @Bean
  CallerAuthenticator callerAuthenticator(
      AuthenticationSettings settings,
      @Value("${EMPLOYEE_INTERNAL_API_TOKEN:}") String internalApiToken) {
    log.info("caller_authentication mode={}", settings.mode());
    return switch (settings.mode()) {
      case GATEWAY -> new GatewayCallerAuthenticator(internalApiToken);
      case JWT -> new JwtCallerAuthenticator(settings.jwt());
    };
  }
}

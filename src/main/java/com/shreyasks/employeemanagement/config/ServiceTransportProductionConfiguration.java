package com.shreyasks.employeemanagement.config;

import static com.shreyasks.employeemanagement.constants.ServiceTransportConstants.HTTPS_CONFIGURATION_FAILURE;
import static com.shreyasks.employeemanagement.constants.ServiceTransportConstants.MTLS_CONFIGURATION_FAILURE;
import static com.shreyasks.employeemanagement.constants.ServiceTransportConstants.PRODUCTION_PROFILE;
import static com.shreyasks.employeemanagement.constants.ServiceTransportConstants.REQUIRED_CLIENT_AUTH;
import static com.shreyasks.employeemanagement.constants.ServiceTransportConstants.SERVER_BUNDLE_NAME;
import static com.shreyasks.employeemanagement.constants.ServiceTransportConstants.SERVER_CLIENT_AUTH_PROPERTY;
import static com.shreyasks.employeemanagement.constants.ServiceTransportConstants.SERVER_SSL_BUNDLE_PROPERTY;
import static com.shreyasks.employeemanagement.constants.ServiceTransportConstants.SERVER_TLS_PROTOCOLS_PROPERTY;
import static com.shreyasks.employeemanagement.constants.ServiceTransportConstants.TLS_1_2;
import static com.shreyasks.employeemanagement.constants.ServiceTransportConstants.TLS_1_3;
import static com.shreyasks.employeemanagement.constants.ServiceTransportConstants.TLS_PROTOCOL_FAILURE;

import java.util.Arrays;
import java.util.Set;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/** Rejects production startup unless the Employee API requires authenticated TLS clients. */
@Component
@Profile(PRODUCTION_PROFILE)
public class ServiceTransportProductionConfiguration implements InitializingBean {

  private final Environment environment;

  public ServiceTransportProductionConfiguration(Environment environment) {
    this.environment = environment;
  }

  @Override
  public void afterPropertiesSet() {
    if (!SERVER_BUNDLE_NAME.equals(environment.getProperty(SERVER_SSL_BUNDLE_PROPERTY))) {
      throw new IllegalStateException(HTTPS_CONFIGURATION_FAILURE);
    }
    if (!REQUIRED_CLIENT_AUTH.equalsIgnoreCase(
        environment.getProperty(SERVER_CLIENT_AUTH_PROPERTY, ""))) {
      throw new IllegalStateException(MTLS_CONFIGURATION_FAILURE);
    }
    String configuredProtocols = environment.getProperty(SERVER_TLS_PROTOCOLS_PROPERTY, "");
    Set<String> protocols =
        Arrays.stream(configuredProtocols.split(","))
            .map(String::trim)
            .filter(protocol -> !protocol.isEmpty())
            .collect(java.util.stream.Collectors.toSet());
    if (protocols.isEmpty() || !Set.of(TLS_1_2, TLS_1_3).containsAll(protocols)) {
      throw new IllegalStateException(TLS_PROTOCOL_FAILURE);
    }
  }
}

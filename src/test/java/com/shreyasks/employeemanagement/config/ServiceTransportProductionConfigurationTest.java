package com.shreyasks.employeemanagement.config;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static com.shreyasks.employeemanagement.constants.ServiceTransportConstants.REQUIRED_CLIENT_AUTH;
import static com.shreyasks.employeemanagement.constants.ServiceTransportConstants.SERVER_BUNDLE_NAME;
import static com.shreyasks.employeemanagement.constants.ServiceTransportConstants.SERVER_CLIENT_AUTH_PROPERTY;
import static com.shreyasks.employeemanagement.constants.ServiceTransportConstants.SERVER_SSL_BUNDLE_PROPERTY;
import static com.shreyasks.employeemanagement.constants.ServiceTransportConstants.SERVER_TLS_PROTOCOLS_PROPERTY;
import static com.shreyasks.employeemanagement.constants.ServiceTransportConstants.TLS_1_2;
import static com.shreyasks.employeemanagement.constants.ServiceTransportConstants.TLS_1_3;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

class ServiceTransportProductionConfigurationTest {

  @Test
  void acceptsRequiredHttpsAndMtlsWithModernProtocols() {
    MockEnvironment environment = validEnvironment();

    assertThatCode(() -> new ServiceTransportProductionConfiguration(environment).afterPropertiesSet())
        .doesNotThrowAnyException();
  }

  @Test
  void rejectsOptionalClientAuthentication() {
    MockEnvironment environment = validEnvironment();
    environment.setProperty(SERVER_CLIENT_AUTH_PROPERTY, "want");

    assertThatThrownBy(
            () -> new ServiceTransportProductionConfiguration(environment).afterPropertiesSet())
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("mutual TLS");
  }

  @Test
  void rejectsLegacyTlsProtocols() {
    MockEnvironment environment = validEnvironment();
    environment.setProperty(SERVER_TLS_PROTOCOLS_PROPERTY, "TLSv1.1");

    assertThatThrownBy(
            () -> new ServiceTransportProductionConfiguration(environment).afterPropertiesSet())
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("TLS 1.2");
  }

  private static MockEnvironment validEnvironment() {
    return new MockEnvironment()
        .withProperty(SERVER_SSL_BUNDLE_PROPERTY, SERVER_BUNDLE_NAME)
        .withProperty(SERVER_CLIENT_AUTH_PROPERTY, REQUIRED_CLIENT_AUTH)
        .withProperty(SERVER_TLS_PROTOCOLS_PROPERTY, TLS_1_3 + "," + TLS_1_2);
  }
}

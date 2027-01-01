package com.shreyasks.employeemanagement.integration.messaging;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static com.shreyasks.employeemanagement.constants.ServiceTransportConstants.NOTIFICATION_CLIENT_SSL_BUNDLE_PROPERTY;
import static com.shreyasks.employeemanagement.constants.ServiceTransportConstants.NOTIFICATION_DESTINATION_PROPERTY;
import static com.shreyasks.employeemanagement.constants.ServiceTransportConstants.NOTIFICATION_INGRESS_TOKEN_PROPERTY;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

class MessagingBrokerProductionConfigurationTest {

  private static final String SECRET = "0123456789abcdef0123456789abcdef";

  @Test
  void acceptsKafkaWithTls() {
    MockEnvironment environment =
        new MockEnvironment()
            .withProperty("suite.messaging.provider", "kafka")
            .withProperty("spring.kafka.properties.security.protocol", "SASL_SSL")
            .withProperty("spring.kafka.properties.sasl.jaas.config", SECRET);

    assertThatCode(
            () ->
                new MessagingBrokerProductionConfiguration(environment).afterPropertiesSet())
        .doesNotThrowAnyException();
  }

  @Test
  void acceptsRabbitMqWithTlsAndStrongCredentials() {
    MockEnvironment environment =
        new MockEnvironment()
            .withProperty("suite.messaging.provider", "rabbitmq")
            .withProperty("spring.rabbitmq.ssl.enabled", "true")
            .withProperty("spring.rabbitmq.username", "employee-publisher")
            .withProperty("spring.rabbitmq.password", SECRET);

    assertThatCode(
            () ->
                new MessagingBrokerProductionConfiguration(environment).afterPropertiesSet())
        .doesNotThrowAnyException();
  }

  @Test
  void rejectsRabbitMqWithoutTls() {
    MockEnvironment environment =
        new MockEnvironment()
            .withProperty("suite.messaging.provider", "rabbitmq")
            .withProperty("spring.rabbitmq.username", "employee-publisher")
            .withProperty("spring.rabbitmq.password", SECRET);

    assertThatThrownBy(
            () ->
                new MessagingBrokerProductionConfiguration(environment).afterPropertiesSet())
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("RabbitMQ connections require TLS");
  }

  @Test
  void acceptsHttpTransportOnlyWithHttpsStrongCredentialAndClientTlsBundle() {
    MockEnvironment environment =
        new MockEnvironment()
            .withProperty("suite.messaging.provider", "http")
            .withProperty(NOTIFICATION_DESTINATION_PROPERTY,
                "https://notification.example.net/internal/v1/notification-intents")
            .withProperty(NOTIFICATION_INGRESS_TOKEN_PROPERTY, SECRET)
            .withProperty(NOTIFICATION_CLIENT_SSL_BUNDLE_PROPERTY, "notification-client");

    assertThatCode(
            () ->
                new MessagingBrokerProductionConfiguration(environment).afterPropertiesSet())
        .doesNotThrowAnyException();
  }

  @Test
  void rejectsHttpTransportWithoutHttps() {
    MockEnvironment environment =
        new MockEnvironment()
            .withProperty("suite.messaging.provider", "http")
            .withProperty(NOTIFICATION_DESTINATION_PROPERTY,
                "http://notification.example.net/internal/v1/notification-intents")
            .withProperty(NOTIFICATION_INGRESS_TOKEN_PROPERTY, SECRET)
            .withProperty(NOTIFICATION_CLIENT_SSL_BUNDLE_PROPERTY, "notification-client");

    assertThatThrownBy(
            () ->
                new MessagingBrokerProductionConfiguration(environment).afterPropertiesSet())
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("HTTPS endpoint");
  }

  @Test
  void rejectsUnknownProvider() {
    MockEnvironment environment = new MockEnvironment().withProperty("suite.messaging.provider", "redis");

    assertThatThrownBy(
            () ->
                new MessagingBrokerProductionConfiguration(environment).afterPropertiesSet())
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("Supported values: kafka, rabbitmq, http");
  }
}

package com.shreyasks.employeemanagement.integration.messaging;

import static com.shreyasks.employeemanagement.constants.ServiceTransportConstants.BROKER_SECRET_FAILURE;
import static com.shreyasks.employeemanagement.constants.ServiceTransportConstants.DEFAULT_MESSAGING_PROVIDER;
import static com.shreyasks.employeemanagement.constants.ServiceTransportConstants.HTTP_NOTIFICATION_SSL_BUNDLE_FAILURE;
import static com.shreyasks.employeemanagement.constants.ServiceTransportConstants.HTTP_NOTIFICATION_TOKEN_FAILURE;
import static com.shreyasks.employeemanagement.constants.ServiceTransportConstants.HTTP_NOTIFICATION_URL_FAILURE;
import static com.shreyasks.employeemanagement.constants.ServiceTransportConstants.HTTP_PROVIDER;
import static com.shreyasks.employeemanagement.constants.ServiceTransportConstants.HTTPS_SCHEME;
import static com.shreyasks.employeemanagement.constants.ServiceTransportConstants.KAFKA_PROVIDER;
import static com.shreyasks.employeemanagement.constants.ServiceTransportConstants.KAFKA_SASL_CONFIG_PROPERTY;
import static com.shreyasks.employeemanagement.constants.ServiceTransportConstants.KAFKA_SASL_SSL_PROTOCOL;
import static com.shreyasks.employeemanagement.constants.ServiceTransportConstants.KAFKA_SECURITY_PROTOCOL_PROPERTY;
import static com.shreyasks.employeemanagement.constants.ServiceTransportConstants.KAFKA_SSL_PROTOCOL;
import static com.shreyasks.employeemanagement.constants.ServiceTransportConstants.KAFKA_TLS_FAILURE;
import static com.shreyasks.employeemanagement.constants.ServiceTransportConstants.MESSAGING_PROVIDER_PROPERTY;
import static com.shreyasks.employeemanagement.constants.ServiceTransportConstants.NOTIFICATION_CLIENT_SSL_BUNDLE_PROPERTY;
import static com.shreyasks.employeemanagement.constants.ServiceTransportConstants.NOTIFICATION_DESTINATION_PROPERTY;
import static com.shreyasks.employeemanagement.constants.ServiceTransportConstants.NOTIFICATION_INGRESS_TOKEN_PROPERTY;
import static com.shreyasks.employeemanagement.constants.ServiceTransportConstants.PRODUCTION_PROFILE;
import static com.shreyasks.employeemanagement.constants.ServiceTransportConstants.RABBITMQ_PROVIDER;
import static com.shreyasks.employeemanagement.constants.ServiceTransportConstants.RABBIT_PASSWORD_PROPERTY;
import static com.shreyasks.employeemanagement.constants.ServiceTransportConstants.RABBIT_TLS_ENABLED_PROPERTY;
import static com.shreyasks.employeemanagement.constants.ServiceTransportConstants.RABBIT_TLS_FAILURE;
import static com.shreyasks.employeemanagement.constants.ServiceTransportConstants.RABBIT_USERNAME_PROPERTY;
import static com.shreyasks.employeemanagement.constants.ServiceTransportConstants.RABBIT_USER_FAILURE;
import static com.shreyasks.employeemanagement.constants.ServiceTransportConstants.UNSUPPORTED_PROVIDER_PREFIX;
import static com.shreyasks.employeemanagement.constants.ServiceTransportConstants.UNSUPPORTED_PROVIDER_SUFFIX;

import java.util.Locale;
import java.net.URI;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/** Enforces transport security for the selected notification transport in production. */
@Component
@Profile(PRODUCTION_PROFILE)
public class MessagingBrokerProductionConfiguration implements InitializingBean {

  private final Environment environment;

  public MessagingBrokerProductionConfiguration(Environment environment) {
    this.environment = environment;
  }

  @Override
  public void afterPropertiesSet() {
    String provider =
        environment
            .getProperty(MESSAGING_PROVIDER_PROPERTY, DEFAULT_MESSAGING_PROVIDER)
            .toLowerCase(Locale.ROOT);
    if (provider.equals(KAFKA_PROVIDER)) {
      validateKafkaSecurity();
    } else if (provider.equals(RABBITMQ_PROVIDER)) {
      validateRabbitMqSecurity();
    } else if (provider.equals(HTTP_PROVIDER)) {
      validateHttpSecurity();
    } else {
      throw new IllegalStateException(
          UNSUPPORTED_PROVIDER_PREFIX + provider + UNSUPPORTED_PROVIDER_SUFFIX);
    }
  }

  private void validateHttpSecurity() {
    String endpoint = environment.getProperty(NOTIFICATION_DESTINATION_PROPERTY, "");
    try {
      URI uri = URI.create(endpoint);
      if (!HTTPS_SCHEME.equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null) {
        throw new IllegalStateException(HTTP_NOTIFICATION_URL_FAILURE);
      }
    } catch (IllegalArgumentException error) {
      throw new IllegalStateException(HTTP_NOTIFICATION_URL_FAILURE, error);
    }
    String token = environment.getProperty(NOTIFICATION_INGRESS_TOKEN_PROPERTY);
    if (isPlaceholderSecret(token)) {
      throw new IllegalStateException(HTTP_NOTIFICATION_TOKEN_FAILURE);
    }
    String sslBundle = environment.getProperty(NOTIFICATION_CLIENT_SSL_BUNDLE_PROPERTY, "");
    if (sslBundle.isBlank()) {
      throw new IllegalStateException(HTTP_NOTIFICATION_SSL_BUNDLE_FAILURE);
    }
  }

  private void validateKafkaSecurity() {
    String protocol =
        environment
            .getProperty(KAFKA_SECURITY_PROTOCOL_PROPERTY, "")
            .toUpperCase(Locale.ROOT);
    if (!protocol.equals(KAFKA_SSL_PROTOCOL) && !protocol.equals(KAFKA_SASL_SSL_PROTOCOL)) {
      throw new IllegalStateException(KAFKA_TLS_FAILURE);
    }
    if (protocol.equals(KAFKA_SASL_SSL_PROTOCOL)) {
      requireSecret(environment.getProperty(KAFKA_SASL_CONFIG_PROPERTY));
    }
  }

  private void validateRabbitMqSecurity() {
    if (!environment.getProperty(RABBIT_TLS_ENABLED_PROPERTY, Boolean.class, false)) {
      throw new IllegalStateException(RABBIT_TLS_FAILURE);
    }
    String username = environment.getProperty(RABBIT_USERNAME_PROPERTY);
    if (username == null || username.isBlank()) {
      throw new IllegalStateException(RABBIT_USER_FAILURE);
    }
    requireSecret(environment.getProperty(RABBIT_PASSWORD_PROPERTY));
  }

  private void requireSecret(String value) {
    if (isPlaceholderSecret(value)) {
      throw new IllegalStateException(BROKER_SECRET_FAILURE);
    }
  }

  private boolean isPlaceholderSecret(String value) {
    return value == null
        || value.length() < 32
        || value.toLowerCase(Locale.ROOT).contains("change-me")
        || value.toLowerCase(Locale.ROOT).contains("replace-with");
  }
}

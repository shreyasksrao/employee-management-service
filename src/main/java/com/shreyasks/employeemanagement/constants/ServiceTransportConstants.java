package com.shreyasks.employeemanagement.constants;

/** Shared production transport-security identifiers for the Employee Management API. */
public final class ServiceTransportConstants {

  public static final String PRODUCTION_PROFILE = "production";
  public static final String SERVER_SSL_BUNDLE_PROPERTY = "server.ssl.bundle";
  public static final String SERVER_CLIENT_AUTH_PROPERTY = "server.ssl.client-auth";
  public static final String SERVER_TLS_PROTOCOLS_PROPERTY = "server.ssl.enabled-protocols";
  public static final String SERVER_BUNDLE_NAME = "employee-server";
  public static final String REQUIRED_CLIENT_AUTH = "need";
  public static final String TLS_1_2 = "TLSv1.2";
  public static final String TLS_1_3 = "TLSv1.3";
  public static final String MESSAGING_PROVIDER_PROPERTY = "suite.messaging.provider";
  public static final String DEFAULT_MESSAGING_PROVIDER = "kafka";
  public static final String KAFKA_PROVIDER = "kafka";
  public static final String RABBITMQ_PROVIDER = "rabbitmq";
  public static final String HTTP_PROVIDER = "http";
  public static final String NOTIFICATION_DESTINATION_PROPERTY =
      "suite.messaging.notification.destination";
  public static final String NOTIFICATION_INGRESS_TOKEN_PROPERTY =
      "suite.messaging.notification.ingress-token";
  public static final String NOTIFICATION_INGRESS_TOKEN_HEADER_PROPERTY =
      "suite.messaging.notification.ingress-token-header";
  public static final String NOTIFICATION_CLIENT_SSL_BUNDLE_PROPERTY =
      "suite.messaging.notification.client-ssl-bundle";
  public static final String NOTIFICATION_CLIENT_TIMEOUT_PROPERTY =
      "suite.messaging.notification.request-timeout-ms";
  public static final String NOTIFICATION_CLIENT_CONNECT_TIMEOUT_PROPERTY =
      "suite.messaging.notification.connect-timeout-ms";
  public static final String DEFAULT_NOTIFICATION_INGRESS_TOKEN_HEADER =
      "X-Notification-Ingress-Key";
  public static final String HTTP_SCHEME = "http";
  public static final String HTTPS_SCHEME = "https";
  public static final String KAFKA_SECURITY_PROTOCOL_PROPERTY =
      "spring.kafka.properties.security.protocol";
  public static final String KAFKA_SASL_CONFIG_PROPERTY =
      "spring.kafka.properties.sasl.jaas.config";
  public static final String RABBIT_TLS_ENABLED_PROPERTY = "spring.rabbitmq.ssl.enabled";
  public static final String RABBIT_USERNAME_PROPERTY = "spring.rabbitmq.username";
  public static final String RABBIT_PASSWORD_PROPERTY = "spring.rabbitmq.password";
  public static final String KAFKA_SSL_PROTOCOL = "SSL";
  public static final String KAFKA_SASL_SSL_PROTOCOL = "SASL_SSL";
  public static final String UNSUPPORTED_PROVIDER_PREFIX = "Unsupported suite.messaging.provider '";
  public static final String UNSUPPORTED_PROVIDER_SUFFIX =
      "'. Supported values: kafka, rabbitmq, http.";
  public static final String HTTP_NOTIFICATION_URL_FAILURE =
      "Production HTTP notification transport requires an HTTPS endpoint.";
  public static final String HTTP_NOTIFICATION_TOKEN_FAILURE =
      "Production HTTP notification transport requires a strong ingress credential.";
  public static final String HTTP_NOTIFICATION_SSL_BUNDLE_FAILURE =
      "Production HTTP notification transport requires a configured client TLS bundle.";
  public static final String HTTP_NOTIFICATION_CONFIGURATION_FAILURE =
      "HTTP notification transport requires its ingress URL, token, and header configuration.";
  public static final String HTTP_NOTIFICATION_SSL_BUNDLE_NOT_FOUND =
      "The configured notification client TLS bundle is unavailable.";
  public static final String KAFKA_TLS_FAILURE =
      "Production Kafka connections require SSL or SASL_SSL.";
  public static final String RABBIT_TLS_FAILURE = "Production RabbitMQ connections require TLS.";
  public static final String RABBIT_USER_FAILURE =
      "Production RabbitMQ connections require an authenticated user.";
  public static final String BROKER_SECRET_FAILURE =
      "Production broker credentials must be non-placeholder values of at least 32 characters.";
  public static final String HTTPS_CONFIGURATION_FAILURE =
      "Production Employee API requires its HTTPS server SSL bundle.";
  public static final String MTLS_CONFIGURATION_FAILURE =
      "Production Employee API requires mutual TLS client authentication.";
  public static final String TLS_PROTOCOL_FAILURE =
      "Production Employee API must allow only TLS 1.2 and/or TLS 1.3.";

  private ServiceTransportConstants() {}
}

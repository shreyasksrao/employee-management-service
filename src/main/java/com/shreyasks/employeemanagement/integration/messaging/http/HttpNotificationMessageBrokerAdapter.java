package com.shreyasks.employeemanagement.integration.messaging.http;

import static com.shreyasks.employeemanagement.constants.ServiceTransportConstants.DEFAULT_NOTIFICATION_INGRESS_TOKEN_HEADER;
import static com.shreyasks.employeemanagement.constants.ServiceTransportConstants.HTTP_NOTIFICATION_CONFIGURATION_FAILURE;
import static com.shreyasks.employeemanagement.constants.ServiceTransportConstants.HTTP_NOTIFICATION_SSL_BUNDLE_NOT_FOUND;
import static com.shreyasks.employeemanagement.constants.ServiceTransportConstants.HTTP_PROVIDER;
import static com.shreyasks.employeemanagement.constants.ServiceTransportConstants.HTTP_SCHEME;
import static com.shreyasks.employeemanagement.constants.ServiceTransportConstants.HTTPS_SCHEME;
import static com.shreyasks.employeemanagement.constants.ServiceTransportConstants.MESSAGING_PROVIDER_PROPERTY;
import static com.shreyasks.employeemanagement.constants.ServiceTransportConstants.NOTIFICATION_CLIENT_CONNECT_TIMEOUT_PROPERTY;
import static com.shreyasks.employeemanagement.constants.ServiceTransportConstants.NOTIFICATION_CLIENT_SSL_BUNDLE_PROPERTY;
import static com.shreyasks.employeemanagement.constants.ServiceTransportConstants.NOTIFICATION_CLIENT_TIMEOUT_PROPERTY;
import static com.shreyasks.employeemanagement.constants.ServiceTransportConstants.NOTIFICATION_INGRESS_TOKEN_HEADER_PROPERTY;
import static com.shreyasks.employeemanagement.constants.ServiceTransportConstants.NOTIFICATION_INGRESS_TOKEN_PROPERTY;

import com.shreyasks.employeemanagement.integration.messaging.BrokerMessage;
import com.shreyasks.employeemanagement.integration.messaging.NotificationMessageBrokerAdapter;
import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.ssl.SslBundles;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/** HTTP transport for posting notification events to a configured Notification Service ingress. */
@Component
@Slf4j
@ConditionalOnProperty(prefix = "suite.messaging", name = "provider", havingValue = HTTP_PROVIDER)
public class HttpNotificationMessageBrokerAdapter implements NotificationMessageBrokerAdapter {

  private final RestClient restClient;
  private final String ingressToken;
  private final String ingressTokenHeader;

  @Autowired
  public HttpNotificationMessageBrokerAdapter(
      ObjectProvider<SslBundles> sslBundles,
      @Value("${" + NOTIFICATION_INGRESS_TOKEN_PROPERTY + ":}") String ingressToken,
      @Value(
              "${"
                  + NOTIFICATION_INGRESS_TOKEN_HEADER_PROPERTY
                  + ":"
                  + DEFAULT_NOTIFICATION_INGRESS_TOKEN_HEADER
                  + "}")
          String ingressTokenHeader,
      @Value("${" + NOTIFICATION_CLIENT_SSL_BUNDLE_PROPERTY + ":}") String sslBundleName,
      @Value("${" + NOTIFICATION_CLIENT_CONNECT_TIMEOUT_PROPERTY + ":3000}") long connectTimeoutMs,
      @Value("${" + NOTIFICATION_CLIENT_TIMEOUT_PROPERTY + ":10000}") long requestTimeoutMs) {
    this(
        createClient(sslBundles, sslBundleName, connectTimeoutMs, requestTimeoutMs),
        ingressToken,
        ingressTokenHeader);
  }

  HttpNotificationMessageBrokerAdapter(
      RestClient restClient, String ingressToken, String ingressTokenHeader) {
    if (ingressToken == null
        || ingressToken.isBlank()
        || ingressTokenHeader == null
        || ingressTokenHeader.isBlank()) {
      throw new IllegalArgumentException(HTTP_NOTIFICATION_CONFIGURATION_FAILURE);
    }
    this.restClient = restClient;
    this.ingressToken = ingressToken;
    this.ingressTokenHeader = ingressTokenHeader;
  }

  @Override
  public void publish(String destination, String routingKey, BrokerMessage message) {
    URI uri = URI.create(destination);
    String scheme = uri.getScheme();
    if (uri.getHost() == null || (!HTTP_SCHEME.equalsIgnoreCase(scheme)
        && !HTTPS_SCHEME.equalsIgnoreCase(scheme))) {
      throw new IllegalArgumentException(HTTP_NOTIFICATION_CONFIGURATION_FAILURE);
    }
    restClient
        .post()
        .uri(uri)
        .contentType(MediaType.APPLICATION_JSON)
        .header(ingressTokenHeader, ingressToken)
        .body(message.payload())
        .retrieve()
        .toBodilessEntity();
    log.debug("notification_http_event_published outboxId={} destinationHost={}",
        message.id(), uri.getHost());
  }

  private static RestClient createClient(
      ObjectProvider<SslBundles> sslBundles,
      String sslBundleName,
      long connectTimeoutMs,
      long requestTimeoutMs) {
    if (connectTimeoutMs < 1 || requestTimeoutMs < 1) {
      throw new IllegalArgumentException(HTTP_NOTIFICATION_CONFIGURATION_FAILURE);
    }
    HttpClient.Builder httpClientBuilder =
        HttpClient.newBuilder().connectTimeout(Duration.ofMillis(connectTimeoutMs));
    if (sslBundleName != null && !sslBundleName.isBlank()) {
      SslBundles configuredBundles = sslBundles.getIfAvailable();
      if (configuredBundles == null) {
        throw new IllegalStateException(HTTP_NOTIFICATION_SSL_BUNDLE_NOT_FOUND);
      }
      try {
        httpClientBuilder.sslContext(configuredBundles.getBundle(sslBundleName).createSslContext());
      } catch (RuntimeException error) {
        throw new IllegalStateException(HTTP_NOTIFICATION_SSL_BUNDLE_NOT_FOUND, error);
      }
    }
    JdkClientHttpRequestFactory requestFactory =
        new JdkClientHttpRequestFactory(httpClientBuilder.build());
    requestFactory.setReadTimeout(Duration.ofMillis(requestTimeoutMs));
    return RestClient.builder().requestFactory(requestFactory).build();
  }
}

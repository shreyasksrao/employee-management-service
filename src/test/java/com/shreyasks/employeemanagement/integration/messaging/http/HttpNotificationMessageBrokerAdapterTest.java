package com.shreyasks.employeemanagement.integration.messaging.http;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.shreyasks.employeemanagement.integration.messaging.BrokerMessage;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class HttpNotificationMessageBrokerAdapterTest {

  private static final String ENDPOINT =
      "http://notification-service/internal/v1/notification-intents";
  private static final String TOKEN_HEADER = "X-Notification-Ingress-Key";
  private static final String TOKEN = "development-ingress-secret";
  private static final String EVENT_JSON = "{\"eventId\":\"event-123\"}";

  @Test
  void postsEventWithConfiguredIngressCredentialAndAcceptsDurableAcknowledgement() {
    RestClient.Builder builder = RestClient.builder();
    MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
    server.expect(requestTo(ENDPOINT))
        .andExpect(method(HttpMethod.POST))
        .andExpect(header(TOKEN_HEADER, TOKEN))
        .andExpect(content().contentType(MediaType.APPLICATION_JSON))
        .andExpect(content().json(EVENT_JSON))
        .andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));
    HttpNotificationMessageBrokerAdapter adapter =
        new HttpNotificationMessageBrokerAdapter(builder.build(), TOKEN, TOKEN_HEADER);

    adapter.publish(ENDPOINT, "unused-over-http", new BrokerMessage("outbox-1", "user-1", EVENT_JSON));

    server.verify();
  }

  @Test
  void throwsOnUnavailableIngressSoTheTransactionalOutboxCanRetry() {
    RestClient.Builder builder = RestClient.builder();
    MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
    server.expect(requestTo(ENDPOINT))
        .andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));
    HttpNotificationMessageBrokerAdapter adapter =
        new HttpNotificationMessageBrokerAdapter(builder.build(), TOKEN, TOKEN_HEADER);

    assertThatThrownBy(
            () -> adapter.publish(ENDPOINT, "unused-over-http", new BrokerMessage("outbox-2", "user-1", EVENT_JSON)))
        .isInstanceOf(org.springframework.web.client.RestClientResponseException.class);

    server.verify();
  }

  @Test
  void startsInAContextWithoutAnHttpClientStarter() {
    new ApplicationContextRunner()
        .withUserConfiguration(HttpNotificationMessageBrokerAdapter.class)
        .withPropertyValues(
            "suite.messaging.provider=http", "suite.messaging.notification.ingress-token=" + TOKEN)
        .run(
            context ->
                assertThat(context).hasSingleBean(HttpNotificationMessageBrokerAdapter.class));
  }
}

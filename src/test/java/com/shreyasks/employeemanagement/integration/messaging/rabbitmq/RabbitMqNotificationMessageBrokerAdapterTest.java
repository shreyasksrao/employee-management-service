package com.shreyasks.employeemanagement.integration.messaging.rabbitmq;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import com.shreyasks.employeemanagement.integration.messaging.BrokerMessage;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.MessagePostProcessor;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;

class RabbitMqNotificationMessageBrokerAdapterTest {

  @Test
  void waitsForBrokerConfirmBeforeReturning() throws Exception {
    RabbitTemplate template = mock(RabbitTemplate.class);
    doAnswer(
            invocation -> {
              CorrelationData correlation = invocation.getArgument(4);
              correlation.getFuture().complete(new CorrelationData.Confirm(true, null));
              return null;
            })
        .when(template)
        .convertAndSend(
            anyString(), anyString(), anyString(), any(MessagePostProcessor.class), any(CorrelationData.class));
    RabbitMqNotificationMessageBrokerAdapter adapter =
        new RabbitMqNotificationMessageBrokerAdapter(template);

    adapter.publish(
        "notification-intents",
        "notification.requested",
        new BrokerMessage("outbox-1", "opaque-subject", "{\"eventId\":\"event-1\"}"));

    verify(template)
        .convertAndSend(
            anyString(), anyString(), anyString(), any(MessagePostProcessor.class), any(CorrelationData.class));
  }

  @Test
  void throwsWhenRabbitMqNacksTheOutboxMessage() {
    RabbitTemplate template = mock(RabbitTemplate.class);
    doAnswer(
            invocation -> {
              CorrelationData correlation = invocation.getArgument(4);
              correlation.getFuture().complete(new CorrelationData.Confirm(false, "broker rejected"));
              return null;
            })
        .when(template)
        .convertAndSend(
            anyString(), anyString(), anyString(), any(MessagePostProcessor.class), any(CorrelationData.class));
    RabbitMqNotificationMessageBrokerAdapter adapter =
        new RabbitMqNotificationMessageBrokerAdapter(template);

    assertThatThrownBy(
            () ->
                adapter.publish(
                    "notification-intents",
                    "notification.requested",
                    new BrokerMessage("outbox-1", "opaque-subject", "{}")))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("did not confirm");
  }
}

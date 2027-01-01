package com.shreyasks.employeemanagement.integration.outbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.shreyasks.employeemanagement.integration.messaging.rabbitmq.RabbitMqNotificationMessageBrokerAdapter;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.rabbit.connection.CachingConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * Opt-in producer half of the RabbitMQ end-to-end smoke test. This leaves one
 * confirmed intent on the configured queue for Notification Service to consume.
 */
@EnabledIfSystemProperty(named = "suite.rabbitmq.integration", matches = "true")
class RabbitMqOutboxIntegrationTest {

  static final UUID OUTBOX_EVENT_ID = UUID.fromString("7102010e-7c48-4ad3-96e0-1632334a0a01");

  @Test
  void publishesOneConfirmedOutboxEventToTheSharedNotificationQueue() throws Exception {
    String exchangeName = setting("SUITE_NOTIFICATION_DESTINATION", "f2k.notification.smoke");
    String routingKey = setting("SUITE_NOTIFICATION_ROUTING_KEY", "notification.requested");
    String queueName = setting("SUITE_NOTIFICATION_QUEUE", "f2k.notification.smoke.queue");
    String deadLetterExchangeName =
        setting("SUITE_NOTIFICATION_DLT_DESTINATION", "f2k.notification.smoke.dead");
    String deadLetterQueueName =
        setting("SUITE_NOTIFICATION_DLT_QUEUE", "f2k.notification.smoke.dead.queue");
    String deadLetterRoutingKey =
        setting("SUITE_NOTIFICATION_DLT_ROUTING_KEY", "notification.requested.dead-letter");
    String queueType = setting("SUITE_NOTIFICATION_RABBITMQ_QUEUE_TYPE", "classic");

    CachingConnectionFactory connectionFactory = connectionFactory();
    try {
      RabbitAdmin admin = new RabbitAdmin(connectionFactory);
      DirectExchange exchange = new DirectExchange(exchangeName, true, false);
      DirectExchange deadLetterExchange =
          new DirectExchange(deadLetterExchangeName, true, false);
      Queue queue =
          QueueBuilder.durable(queueName)
              .withArgument("x-queue-type", queueType)
              .deadLetterExchange(deadLetterExchangeName)
              .deadLetterRoutingKey(deadLetterRoutingKey)
              .build();
      Queue deadLetterQueue =
          QueueBuilder.durable(deadLetterQueueName).withArgument("x-queue-type", queueType).build();
      admin.declareExchange(exchange);
      admin.declareExchange(deadLetterExchange);
      admin.declareQueue(queue);
      admin.declareQueue(deadLetterQueue);
      admin.declareBinding(BindingBuilder.bind(queue).to(exchange).with(routingKey));
      admin.declareBinding(
          BindingBuilder.bind(deadLetterQueue).to(deadLetterExchange).with(deadLetterRoutingKey));

      RabbitTemplate rabbitTemplate = new RabbitTemplate(connectionFactory);
      rabbitTemplate.setMandatory(true);
      NotificationOutboxRepository repository = mock(NotificationOutboxRepository.class);
      OutboxMessage outboxMessage =
          new OutboxMessage(
              UUID.fromString("8102010e-7c48-4ad3-96e0-1632334a0a01"),
              "pi-rabbit-smoke-user",
              eventJson(),
              1);
      when(repository.claimBatch(25)).thenReturn(List.of(outboxMessage));

      NotificationOutboxPublisher publisher =
          new NotificationOutboxPublisher(
              repository, new RabbitMqNotificationMessageBrokerAdapter(rabbitTemplate), new io.micrometer.core.instrument.simple.SimpleMeterRegistry());
      ReflectionTestUtils.setField(publisher, "destination", exchangeName);
      ReflectionTestUtils.setField(publisher, "routingKey", routingKey);
      ReflectionTestUtils.setField(publisher, "batchSize", 25);

      publisher.publishPending();

      verify(repository).markPublished(outboxMessage.id());
      var queueInfo = admin.getQueueInfo(queueName);
      assertThat(queueInfo).isNotNull();
      assertThat(queueInfo.getMessageCount()).isEqualTo(1);
    } finally {
      connectionFactory.destroy();
    }
  }

  private static CachingConnectionFactory connectionFactory() {
    CachingConnectionFactory factory =
        new CachingConnectionFactory(setting("SPRING_RABBITMQ_HOST", "localhost"));
    factory.setPort(Integer.parseInt(setting("SPRING_RABBITMQ_PORT", "5672")));
    factory.setUsername(setting("SPRING_RABBITMQ_USERNAME", "guest"));
    factory.setPassword(setting("SPRING_RABBITMQ_PASSWORD", "guest"));
    factory.setVirtualHost(setting("SPRING_RABBITMQ_VIRTUAL_HOST", "/"));
    factory.setPublisherConfirmType(CachingConnectionFactory.ConfirmType.CORRELATED);
    factory.setPublisherReturns(true);
    return factory;
  }

  private static String eventJson() {
    return "{\"eventId\":\""
        + OUTBOX_EVENT_ID
        + "\",\"eventType\":\"notification.requested\",\"schemaVersion\":2,"
        + "\"occurredAt\":\"2026-11-08T10:00:00Z\",\"payload\":{" 
        + "\"recipientId\":\"smoke-user-123\","
        + "\"notificationType\":\"com.example.task.ready\","
        + "\"title\":\"A task is ready\",\"message\":\"The task is ready for processing.\","
        + "\"resourceType\":\"task\",\"resourceId\":\"task-123\","
        + "\"channels\":[\"IN_APP\"]}}";
  }

  private static String setting(String name, String defaultValue) {
    String value = System.getenv(name);
    return value == null || value.isBlank() ? defaultValue : value;
  }
}

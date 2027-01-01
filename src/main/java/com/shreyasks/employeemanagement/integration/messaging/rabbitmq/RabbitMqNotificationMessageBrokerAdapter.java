package com.shreyasks.employeemanagement.integration.messaging.rabbitmq;

import com.shreyasks.employeemanagement.integration.messaging.BrokerMessage;
import com.shreyasks.employeemanagement.integration.messaging.NotificationMessageBrokerAdapter;
import java.util.concurrent.TimeUnit;
import lombok.RequiredArgsConstructor;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** RabbitMQ publisher implementation with durable message metadata and publisher confirms. */
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "suite.messaging", name = "provider", havingValue = "rabbitmq")
public class RabbitMqNotificationMessageBrokerAdapter
    implements NotificationMessageBrokerAdapter {

  private final RabbitTemplate rabbitTemplate;

  @Value("${suite.messaging.rabbitmq.publish-confirm-timeout-seconds:10}")
  private long publishConfirmTimeoutSeconds;

  @Override
  public void publish(String exchange, String routingKey, BrokerMessage message) throws Exception {
    CorrelationData confirmation = new CorrelationData(message.id());
    rabbitTemplate.convertAndSend(
        exchange,
        routingKey,
        message.payload(),
        outbound -> {
          outbound.getMessageProperties().setMessageId(message.id());
          outbound.getMessageProperties().setHeader("suite.message-key", message.key());
          outbound.getMessageProperties().setContentType("application/json");
          outbound.getMessageProperties().setDeliveryMode(MessageDeliveryMode.PERSISTENT);
          return outbound;
        },
        confirmation);

    CorrelationData.Confirm result =
        confirmation.getFuture().get(publishConfirmTimeoutSeconds, TimeUnit.SECONDS);
    if (!result.ack()) {
      throw new IllegalStateException("RabbitMQ did not confirm the notification intent.");
    }
    if (confirmation.getReturned() != null) {
      throw new IllegalStateException("RabbitMQ returned the notification intent as unroutable.");
    }
  }
}

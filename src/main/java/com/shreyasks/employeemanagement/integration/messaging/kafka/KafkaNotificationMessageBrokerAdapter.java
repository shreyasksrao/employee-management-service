package com.shreyasks.employeemanagement.integration.messaging.kafka;

import com.shreyasks.employeemanagement.integration.messaging.BrokerMessage;
import com.shreyasks.employeemanagement.integration.messaging.NotificationMessageBrokerAdapter;
import java.util.concurrent.TimeUnit;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

/** Kafka producer implementation; the recipient key becomes the Kafka record key. */
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(
    prefix = "suite.messaging", name = "provider", havingValue = "kafka", matchIfMissing = true)
public class KafkaNotificationMessageBrokerAdapter implements NotificationMessageBrokerAdapter {

  private final KafkaTemplate<String, String> kafkaTemplate;

  @Override
  public void publish(String destination, String routingKey, BrokerMessage message) throws Exception {
    kafkaTemplate.send(destination, message.key(), message.payload()).get(10, TimeUnit.SECONDS);
  }
}

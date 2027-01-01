package com.shreyasks.employeemanagement.integration.outbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.shreyasks.employeemanagement.integration.messaging.kafka.KafkaNotificationMessageBrokerAdapter;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.test.EmbeddedKafkaBroker;
import org.springframework.kafka.test.context.EmbeddedKafka;
import org.springframework.kafka.test.utils.KafkaTestUtils;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.test.util.ReflectionTestUtils;

@SpringJUnitConfig(classes = NotificationOutboxKafkaIntegrationTest.TestConfiguration.class)
@EmbeddedKafka(
    partitions = 1,
    topics = NotificationOutboxKafkaIntegrationTest.TOPIC,
    bootstrapServersProperty = "spring.kafka.bootstrap-servers")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class NotificationOutboxKafkaIntegrationTest {

  static final String TOPIC = "notification-outbox-integration";

  @Autowired private EmbeddedKafkaBroker broker;

  @Test
  void publishesClaimedOutboxEventWithRecipientKey() throws Exception {
    String subject = "opaque-recipient-subject";
    String payload =
        "{\"eventId\":\"e67ee88d-814c-4f8b-b25d-3e46fd64be96\","
            + "\"eventType\":\"notification.requested\",\"schemaVersion\":2,"
            + "\"occurredAt\":\"2026-11-08T10:00:00Z\",\"payload\":{"
            + "\"recipientId\":\"opaque-recipient-id\","
            + "\"notificationType\":\"com.example.task.ready\","
            + "\"title\":\"A task is ready\","
            + "\"message\":\"The task is ready for processing.\","
            + "\"resourceType\":\"task\",\"resourceId\":\"task-123\","
            + "\"channels\":[\"IN_APP\"]}}";
    OutboxMessage message = new OutboxMessage(UUID.randomUUID(), subject, payload, 1);
    NotificationOutboxRepository repository = mock(NotificationOutboxRepository.class);
    when(repository.claimBatch(25)).thenReturn(List.of(message));

    Map<String, Object> producerProperties = KafkaTestUtils.producerProps(broker);
    producerProperties.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
    producerProperties.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
    KafkaTemplate<String, String> kafkaTemplate =
        new KafkaTemplate<>(new DefaultKafkaProducerFactory<>(producerProperties));
    NotificationOutboxPublisher publisher =
        new NotificationOutboxPublisher(
            repository, new KafkaNotificationMessageBrokerAdapter(kafkaTemplate), new io.micrometer.core.instrument.simple.SimpleMeterRegistry());
    ReflectionTestUtils.setField(publisher, "destination", TOPIC);
    ReflectionTestUtils.setField(publisher, "routingKey", "notification.requested");
    ReflectionTestUtils.setField(publisher, "batchSize", 25);

    publisher.publishPending();
    verify(repository).markPublished(message.id());

    Map<String, Object> consumerProperties =
        KafkaTestUtils.consumerProps(broker, "notification-outbox-test", false);
    consumerProperties.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
    consumerProperties.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
    try (KafkaConsumer<String, String> consumer = new KafkaConsumer<>(consumerProperties)) {
      broker.consumeFromAnEmbeddedTopic(consumer, TOPIC);
      ConsumerRecord<String, String> record =
          KafkaTestUtils.getSingleRecord(consumer, TOPIC, Duration.ofSeconds(10));

      assertThat(record.key()).isEqualTo(subject);
      assertThat(record.value()).isEqualTo(payload);
    } finally {
      kafkaTemplate.destroy();
    }
  }

  @Configuration
  static class TestConfiguration {}
}

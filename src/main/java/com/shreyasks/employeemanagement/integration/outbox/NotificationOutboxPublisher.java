package com.shreyasks.employeemanagement.integration.outbox;

import com.shreyasks.employeemanagement.integration.messaging.BrokerMessage;
import com.shreyasks.employeemanagement.integration.messaging.NotificationMessageBrokerAdapter;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
@ConditionalOnProperty(
    prefix = "employee.notification-outbox", name = "enabled", havingValue = "true", matchIfMissing = true)
public class NotificationOutboxPublisher {

  private final NotificationOutboxRepository repository;
  private final NotificationMessageBrokerAdapter brokerAdapter;
  private final MeterRegistry meterRegistry;

  @Value("${suite.messaging.notification.destination:suite.notification-intents.v1}")
  private String destination;

  @Value("${suite.messaging.notification.routing-key:notification.requested}")
  private String routingKey;

  @Value("${employee.notification-outbox.batch-size:25}")
  private int batchSize;

  @Value("${" + NotificationOutboxConstants.MAX_ATTEMPTS_PROPERTY + ":25}")
  private int maxAttempts = NotificationOutboxConstants.DEFAULT_MAX_ATTEMPTS;

  @Scheduled(fixedDelayString = "${employee.notification-outbox.poll-interval-ms:1000}")
  public void publishPending() {
    if (maxAttempts < 1) {
      throw new IllegalStateException(NotificationOutboxConstants.MAX_ATTEMPTS_CONFIGURATION_FAILURE);
    }
    List<OutboxMessage> messages = repository.claimBatch(batchSize);
    for (OutboxMessage message : messages) {
      try {
        brokerAdapter.publish(
            destination,
            routingKey,
            new BrokerMessage(message.id().toString(), message.aggregateKey(), message.payload()));
        repository.markPublished(message.id());
        recordAttempt("published");
        log.info("notification_outbox_published outboxId={}", message.id());
      } catch (Exception error) {
        repository.markFailed(
            message.id(),
            message.attempts(),
            maxAttempts,
            NotificationOutboxConstants.TRANSPORT_PUBLISH_FAILURE
                + " "
                + error.getClass().getSimpleName());
        recordAttempt(message.attempts() >= maxAttempts ? "dead_lettered" : "retry");
        log.warn(
            "notification_outbox_publish_failed outboxId={} attempts={} errorType={}",
            message.id(),
            message.attempts(),
            error.getClass().getSimpleName());
      }
    }
  }

  private void recordAttempt(String result) {
    meterRegistry
        .counter("employee.notification.outbox.publish.attempts", "result", result)
        .increment();
  }
}

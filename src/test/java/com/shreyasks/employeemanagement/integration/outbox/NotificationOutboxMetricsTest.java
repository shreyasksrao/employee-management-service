package com.shreyasks.employeemanagement.integration.outbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.shreyasks.employeemanagement.integration.messaging.NotificationMessageBrokerAdapter;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.test.util.ReflectionTestUtils;

class NotificationOutboxMetricsTest {

  private final NotificationOutboxRepository repository = mock(NotificationOutboxRepository.class);
  private final SimpleMeterRegistry registry = new SimpleMeterRegistry();

  @Test
  void gaugesReportQueueDepthDeadLettersAndOldestAge() {
    when(repository.countPending()).thenReturn(7L);
    when(repository.countDeadLetters()).thenReturn(2L);
    when(repository.oldestPendingAgeSeconds()).thenReturn(95.5);
    new NotificationOutboxMetrics(repository).bindTo(registry);

    assertThat(registry.get("employee.notification.outbox.pending").gauge().value()).isEqualTo(7);
    assertThat(registry.get("employee.notification.outbox.dead.letters").gauge().value())
        .isEqualTo(2);
    assertThat(registry.get("employee.notification.outbox.oldest.pending.age").gauge().value())
        .isEqualTo(95.5);
  }

  @Test
  void aDatabaseErrorReportsNoValueInsteadOfFailingTheScrape() {
    when(repository.countPending())
        .thenThrow(new DataAccessResourceFailureException("database down"));
    new NotificationOutboxMetrics(repository).bindTo(registry);

    assertThat(registry.get("employee.notification.outbox.pending").gauge().value()).isNaN();
  }

  @Test
  void publisherCountsPublishedRetriedAndDeadLetteredAttempts() throws Exception {
    NotificationMessageBrokerAdapter adapter = mock(NotificationMessageBrokerAdapter.class);
    OutboxMessage ok = new OutboxMessage(UUID.randomUUID(), "key-1", "{}", 1);
    OutboxMessage retry = new OutboxMessage(UUID.randomUUID(), "key-2", "{}", 3);
    OutboxMessage last = new OutboxMessage(UUID.randomUUID(), "key-3", "{}", 25);
    when(repository.claimBatch(anyInt())).thenReturn(List.of(ok, retry, last));
    doThrow(new IllegalStateException("broker down"))
        .when(adapter)
        .publish(anyString(), anyString(), org.mockito.ArgumentMatchers.argThat(
            message -> !message.id().equals(ok.id().toString())));
    NotificationOutboxPublisher publisher =
        new NotificationOutboxPublisher(repository, adapter, registry);
    ReflectionTestUtils.setField(publisher, "destination", "topic");
    ReflectionTestUtils.setField(publisher, "routingKey", "key");
    ReflectionTestUtils.setField(publisher, "batchSize", 25);
    ReflectionTestUtils.setField(publisher, "maxAttempts", 25);

    publisher.publishPending();

    assertThat(count("published")).isEqualTo(1);
    assertThat(count("retry")).isEqualTo(1);
    assertThat(count("dead_lettered")).isEqualTo(1);
  }

  private double count(String result) {
    return registry
        .get("employee.notification.outbox.publish.attempts")
        .tag("result", result)
        .counter()
        .count();
  }
}

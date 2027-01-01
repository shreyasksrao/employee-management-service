package com.shreyasks.employeemanagement.integration.outbox;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.binder.MeterBinder;
import java.util.function.ToDoubleFunction;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * Queue-depth gauges for the notification outbox, read from the database at scrape time. They
 * work whether or not the publisher is enabled, so a growing backlog is visible either way.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class NotificationOutboxMetrics implements MeterBinder {

  private final NotificationOutboxRepository repository;

  @Override
  public void bindTo(MeterRegistry registry) {
    gauge(registry, "employee.notification.outbox.pending",
        "Notification events waiting to be sent", "messages", r -> r.countPending());
    gauge(registry, "employee.notification.outbox.dead.letters",
        "Notification events that exhausted their retries", "messages", r -> r.countDeadLetters());
    gauge(registry, "employee.notification.outbox.oldest.pending.age",
        "Age of the oldest notification event waiting to be sent", "seconds",
        r -> r.oldestPendingAgeSeconds());
  }

  private void gauge(
      MeterRegistry registry,
      String name,
      String description,
      String unit,
      ToDoubleFunction<NotificationOutboxRepository> value) {
    Gauge.builder(name, repository, r -> safely(name, r, value))
        .description(description)
        .baseUnit(unit)
        .register(registry);
  }

  // A scrape must not fail because the database is briefly unavailable; report "no value".
  private double safely(
      String name, NotificationOutboxRepository r, ToDoubleFunction<NotificationOutboxRepository> value) {
    try {
      return value.applyAsDouble(r);
    } catch (RuntimeException error) {
      log.warn("metric_read_failed metric={} errorType={}", name, error.getClass().getSimpleName());
      return Double.NaN;
    }
  }
}

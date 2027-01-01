package com.shreyasks.employeemanagement.timeentry;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class TimeEntryMonthlyAggregationJobTest {

  private static final Instant NOW = Instant.parse("2026-12-13T02:15:00Z");
  private final TimeEntryMonthlyAggregationService service =
      mock(TimeEntryMonthlyAggregationService.class);
  private final SimpleMeterRegistry registry = new SimpleMeterRegistry();
  private final TimeEntryMonthlyAggregationJob job =
      new TimeEntryMonthlyAggregationJob(service, registry, Clock.fixed(NOW, ZoneOffset.UTC));

  @Test
  void aSuccessfulRunIsTimedAndRecordsItsTime() {
    when(service.aggregateDaily()).thenReturn(true);
    assertThat(lastSuccess()).isZero();

    job.runDailyAggregation();

    assertThat(runs("success")).isEqualTo(1);
    assertThat(lastSuccess()).isEqualTo(NOW.getEpochSecond());
  }

  @Test
  void skippedAndFailedRunsAreCountedWithoutMovingTheLastSuccess() {
    when(service.aggregateDaily()).thenReturn(false).thenThrow(new IllegalStateException("db"));

    job.runDailyAggregation();
    job.runDailyAggregation();

    assertThat(runs("skipped")).isEqualTo(1);
    assertThat(runs("failure")).isEqualTo(1);
    assertThat(lastSuccess()).isZero();
  }

  private long runs(String outcome) {
    return registry
        .get(TimeEntryMonthlyAggregationJob.TIMER)
        .tag("outcome", outcome)
        .timer()
        .count();
  }

  private double lastSuccess() {
    return registry.get(TimeEntryMonthlyAggregationJob.LAST_SUCCESS).gauge().value();
  }
}

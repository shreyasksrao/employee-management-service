package com.shreyasks.employeemanagement.timeentry;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.time.Clock;
import java.util.concurrent.atomic.AtomicLong;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@Slf4j
public class TimeEntryMonthlyAggregationJob {

  static final String TIMER = "employee.time.entry.aggregation";
  static final String LAST_SUCCESS = "employee.time.entry.aggregation.last.success";

  private final TimeEntryMonthlyAggregationService service;
  private final MeterRegistry meterRegistry;
  private final Clock clock;
  private final AtomicLong lastSuccessEpochSeconds = new AtomicLong();

  public TimeEntryMonthlyAggregationJob(
      TimeEntryMonthlyAggregationService service, MeterRegistry meterRegistry, Clock clock) {
    this.service = service;
    this.meterRegistry = meterRegistry;
    this.clock = clock;
    // 0 until the first successful run after startup; alert when it is too old.
    Gauge.builder(LAST_SUCCESS, lastSuccessEpochSeconds, AtomicLong::get)
        .description("Unix time of the last successful monthly time-entry aggregation run")
        .baseUnit("seconds")
        .register(meterRegistry);
  }

  @Scheduled(
      cron = "${employee.time-entry-aggregation.cron:0 15 2 * * *}",
      zone = "${employee.time-entry-aggregation.zone:UTC}")
  public void runDailyAggregation() {
    Timer.Sample sample = Timer.start(meterRegistry);
    String outcome;
    try {
      if (service.aggregateDaily()) {
        outcome = "success";
        lastSuccessEpochSeconds.set(clock.instant().getEpochSecond());
      } else {
        outcome = "skipped";
      }
    } catch (RuntimeException error) {
      outcome = "failure";
      log.error("Daily monthly time-entry aggregation failed; dirty months will be retried.", error);
    }
    sample.stop(
        Timer.builder(TIMER)
            .description("Monthly time-entry aggregation runs")
            .tag("outcome", outcome)
            .register(meterRegistry));
  }
}

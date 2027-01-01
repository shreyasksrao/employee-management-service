package com.shreyasks.employeemanagement.timeentry;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class TimeEntryMonthlySummaryBuilderTest {

  @Test
  void combinesStoredAggregatesAndFallbackEntriesByMonthAndTag() {
    UUID employeeOne = UUID.randomUUID();
    UUID employeeTwo = UUID.randomUUID();
    List<MonthlyTimeEntryAggregate> aggregates =
        List.of(
            new MonthlyTimeEntryAggregate(
                LocalDate.parse("2026-03-01"), employeeOne, "feature", 2, 7_200_000),
            new MonthlyTimeEntryAggregate(
                LocalDate.parse("2026-03-01"), employeeTwo, "feature", 1, 3_600_000),
            new MonthlyTimeEntryAggregate(
                LocalDate.parse("2026-03-01"), employeeOne, "admin", 1, 1_800_000));
    List<TimeEntry> fallbackEntries =
        List.of(
            new TimeEntry(
                UUID.randomUUID(),
                employeeTwo,
                Instant.parse("2026-03-31T19:00:00Z"),
                Instant.parse("2026-03-31T20:00:00Z"),
                "Planning",
                "planning",
                null,
                null));

    List<TimeEntrySummary.TimeEntryMonthSummary> summaries =
        TimeEntryMonthlySummaryBuilder.build(
            aggregates, fallbackEntries, ZoneId.of("Asia/Kolkata"));

    assertThat(summaries).hasSize(2);
    assertThat(summaries.get(0).month()).isEqualTo("2026-03");
    assertThat(summaries.get(0).entryCount()).isEqualTo(4);
    assertThat(summaries.get(0).totalHours()).isEqualTo(3.5);
    assertThat(summaries.get(0).employeeCount()).isEqualTo(2);
    assertThat(summaries.get(0).tagCount()).isEqualTo(2);
    assertThat(summaries.get(0).byTag())
        .extracting(TimeEntrySummary.TimeEntryTagSummary::tag)
        .containsExactly("feature", "admin");
    assertThat(summaries.get(1).month()).isEqualTo("2026-04");
    assertThat(summaries.get(1).totalHours()).isEqualTo(1.0);
  }
}

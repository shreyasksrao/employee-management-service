package com.shreyasks.employeemanagement.timeentry;

import java.time.YearMonth;
import java.time.ZoneId;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

final class TimeEntryMonthlySummaryBuilder {

  private static final double MILLISECONDS_PER_HOUR = 3_600_000.0;

  private TimeEntryMonthlySummaryBuilder() {}

  static List<TimeEntrySummary.TimeEntryMonthSummary> build(
      Collection<MonthlyTimeEntryAggregate> aggregates,
      Collection<TimeEntry> fallbackEntries,
      ZoneId zone) {
    Map<YearMonth, MonthTotals> months = new TreeMap<>();
    for (MonthlyTimeEntryAggregate aggregate : aggregates) {
      YearMonth month = YearMonth.from(aggregate.entryMonth());
      months
          .computeIfAbsent(month, ignored -> new MonthTotals())
          .add(
              aggregate.workTag(),
              aggregate.entryCount(),
              aggregate.totalMilliseconds(),
              aggregate.employeeId());
    }
    for (TimeEntry entry : fallbackEntries) {
      long durationMilliseconds =
          entry.getEndTime().toEpochMilli() - entry.getStartTime().toEpochMilli();
      months
          .computeIfAbsent(
              YearMonth.from(entry.getStartTime().atZone(zone)),
              ignored -> new MonthTotals())
          .add(entry.getWorkTag(), 1, durationMilliseconds, entry.getEmployeeId());
    }

    return months.entrySet().stream()
        .map(entry -> entry.getValue().toSummary(entry.getKey()))
        .toList();
  }

  private static final class MonthTotals {

    private final Map<String, TagTotals> tags = new HashMap<>();

    private void add(String tag, long count, long milliseconds, UUID employeeId) {
      tags.computeIfAbsent(tag, ignored -> new TagTotals()).add(count, milliseconds, employeeId);
    }

    private TimeEntrySummary.TimeEntryMonthSummary toSummary(YearMonth month) {
      long entryCount = tags.values().stream().mapToLong(value -> value.entryCount).sum();
      long totalMilliseconds =
          tags.values().stream().mapToLong(value -> value.totalMilliseconds).sum();
      Set<UUID> employees = new HashSet<>();
      tags.values().forEach(value -> employees.addAll(value.employeeIds));
      List<TimeEntrySummary.TimeEntryTagSummary> byTag =
          tags.entrySet().stream()
              .sorted(
                  Comparator.<Map.Entry<String, TagTotals>>comparingLong(
                          value -> value.getValue().totalMilliseconds)
                      .reversed()
                      .thenComparing(Map.Entry::getKey))
              .map(
                  value ->
                      new TimeEntrySummary.TimeEntryTagSummary(
                          value.getKey(),
                          value.getValue().entryCount,
                          value.getValue().totalMilliseconds / MILLISECONDS_PER_HOUR))
              .toList();
      return new TimeEntrySummary.TimeEntryMonthSummary(
          month.toString(),
          entryCount,
          totalMilliseconds / MILLISECONDS_PER_HOUR,
          employees.size(),
          tags.size(),
          byTag);
    }
  }

  private static final class TagTotals {

    private long entryCount;

    private long totalMilliseconds;

    private final Set<UUID> employeeIds = new HashSet<>();

    private void add(long count, long milliseconds, UUID employeeId) {
      entryCount += count;
      totalMilliseconds += milliseconds;
      employeeIds.add(employeeId);
    }
  }
}

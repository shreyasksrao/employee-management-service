package com.shreyasks.employeemanagement.timeentry;

import java.util.List;

public record TimeEntrySummary(
    long entryCount,
    double totalHours,
    long employeeCount,
    long tagCount,
    List<TimeEntryTagSummary> byTag,
    List<TimeEntryDaySummary> byDay,
    List<TimeEntryMonthSummary> byMonth) {

  public record TimeEntryTagSummary(String tag, long entryCount, double hours) {}

  public record TimeEntryDaySummary(String date, long entryCount, double hours) {}

  public record TimeEntryMonthSummary(
      String month,
      long entryCount,
      double totalHours,
      long employeeCount,
      long tagCount,
      List<TimeEntryTagSummary> byTag) {}
}

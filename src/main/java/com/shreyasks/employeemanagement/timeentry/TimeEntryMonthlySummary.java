package com.shreyasks.employeemanagement.timeentry;

import java.util.List;

public record TimeEntryMonthlySummary(List<TimeEntrySummary.TimeEntryMonthSummary> byMonth) {}

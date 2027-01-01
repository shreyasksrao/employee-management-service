package com.shreyasks.employeemanagement.timeentry;

import java.time.LocalDate;
import java.util.UUID;

record MonthlyTimeEntryAggregate(
    LocalDate entryMonth,
    UUID employeeId,
    String workTag,
    long entryCount,
    long totalMilliseconds) {}

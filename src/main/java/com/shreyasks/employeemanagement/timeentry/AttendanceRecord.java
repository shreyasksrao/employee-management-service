package com.shreyasks.employeemanagement.timeentry;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record AttendanceRecord(
    UUID id,
    UUID employeeId,
    LocalDate attendanceDate,
    Instant checkInAt,
    Instant checkOutAt,
    double totalWorkedHours,
    long workEntryCount,
    String source,
    Instant createdAt,
    Instant updatedAt) {}

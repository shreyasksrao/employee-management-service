package com.shreyasks.employeemanagement.attendance;

import java.util.List;
import java.util.UUID;

/** One employee's month, with one entry per calendar day. */
public record AttendanceMonth(
    UUID employeeId,
    String employeeCode,
    String firstName,
    String lastName,
    String department,
    List<AttendanceDay> days,
    AttendanceTotals totals) {}

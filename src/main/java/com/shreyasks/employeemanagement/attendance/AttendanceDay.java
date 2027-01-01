package com.shreyasks.employeemanagement.attendance;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.LocalDate;

/** {@code workingDay} is the weekday setting alone: true also on a holiday or before hiring. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record AttendanceDay(
    LocalDate date,
    AttendanceStatus status,
    double workedHours,
    String leaveType,
    String holidayName,
    boolean workingDay) {}

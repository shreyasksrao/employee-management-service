package com.shreyasks.employeemanagement.attendance;

import java.util.List;

/** Days by status, plus hours recorded in the month and weekends or holidays with work. */
public record AttendanceTotals(
    long present,
    long halfDay,
    long absent,
    long leave,
    long holiday,
    long weekend,
    long daysOffWorked,
    double workedHours) {

  static AttendanceTotals of(List<AttendanceDay> days) {
    return new AttendanceTotals(
        count(days, AttendanceStatus.PRESENT),
        count(days, AttendanceStatus.HALF_DAY),
        count(days, AttendanceStatus.ABSENT),
        count(days, AttendanceStatus.LEAVE),
        count(days, AttendanceStatus.HOLIDAY),
        count(days, AttendanceStatus.WEEKEND),
        days.stream()
            .filter(
                day ->
                    day.workedHours() > 0
                        && (day.status() == AttendanceStatus.HOLIDAY
                            || day.status() == AttendanceStatus.WEEKEND))
            .count(),
        days.stream().mapToDouble(AttendanceDay::workedHours).sum());
  }

  private static long count(List<AttendanceDay> days, AttendanceStatus status) {
    return days.stream().filter(day -> day.status() == status).count();
  }
}

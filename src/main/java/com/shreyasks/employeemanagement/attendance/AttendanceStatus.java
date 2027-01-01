package com.shreyasks.employeemanagement.attendance;

public enum AttendanceStatus {
  PRESENT,
  HALF_DAY,
  ABSENT,
  LEAVE,
  HOLIDAY,
  WEEKEND,
  /** Today, until a full day is recorded, and every working day after it. */
  UPCOMING,
  /** Before the hire date, or after a terminated employee's last recorded work. */
  NOT_EMPLOYED
}

package com.shreyasks.employeemanagement.attendance;

import java.util.List;

public record TeamAttendance(String month, List<AttendanceMonth> employees) {}

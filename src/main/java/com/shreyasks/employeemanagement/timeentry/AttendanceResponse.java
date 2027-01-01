package com.shreyasks.employeemanagement.timeentry;

import java.util.List;

public record AttendanceResponse(List<AttendanceRecord> attendanceRecords) {}

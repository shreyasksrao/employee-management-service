package com.shreyasks.employeemanagement.attendance;

import com.shreyasks.employeemanagement.exception.DomainErrors;
import com.shreyasks.employeemanagement.http.EmployeeAccess;
import jakarta.servlet.http.HttpServletRequest;
import java.time.DateTimeException;
import java.time.YearMonth;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * InternalApiKeyFilter limits who may be asked about. The team path is for managers only, and the
 * admin path lets a platform administrator read anyone's month, which payroll is calculated from.
 */
@RestController
@RequiredArgsConstructor
public class MonthlyAttendanceController {

  public static final String MONTH_PATH = "/api/v1/attendance/month";
  public static final String TEAM_PATH = "/api/v1/attendance/team";
  public static final String ADMIN_PATH = "/api/v1/admin/attendance";

  private final MonthlyAttendanceService service;

  @GetMapping({MONTH_PATH, ADMIN_PATH})
  public AttendanceMonth month(@RequestParam UUID employeeId, @RequestParam String month) {
    return service.month(employeeId, parse(month));
  }

  @GetMapping(TEAM_PATH)
  public TeamAttendance team(@RequestParam String month, HttpServletRequest request) {
    UUID managerId = (UUID) request.getAttribute(EmployeeAccess.EMPLOYEE_ATTRIBUTE);
    YearMonth value = parse(month);
    return new TeamAttendance(value.toString(), service.team(managerId, value));
  }

  private static YearMonth parse(String month) {
    try {
      YearMonth value = YearMonth.parse(month.trim());
      if (value.getYear() >= 2000 && value.getYear() <= 2100) return value;
    } catch (DateTimeException ignored) {
      // Reported below.
    }
    throw DomainErrors.invalidQuery("month must use YYYY-MM format, between 2000 and 2100.");
  }
}

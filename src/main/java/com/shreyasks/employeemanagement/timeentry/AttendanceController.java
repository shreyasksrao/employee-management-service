package com.shreyasks.employeemanagement.timeentry;

import com.shreyasks.employeemanagement.exception.DomainErrors;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class AttendanceController {

  private final AttendanceService service;

  @GetMapping("/api/v1/attendance")
  public AttendanceResponse list(
      @RequestParam(required = false) UUID employeeId,
      @RequestParam String from,
      @RequestParam String to) {
    return service.list(employeeId, parseDate(from, "from"), parseDate(to, "to"));
  }

  private LocalDate parseDate(String value, String name) {
    try {
      return LocalDate.parse(value.trim());
    } catch (DateTimeParseException | NullPointerException error) {
      throw DomainErrors.invalidQuery(name + " must use YYYY-MM-DD format.");
    }
  }
}

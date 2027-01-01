package com.shreyasks.employeemanagement.timeentry;

import com.shreyasks.employeemanagement.exception.DomainErrors;
import jakarta.validation.Valid;
import java.time.Instant;
import java.time.YearMonth;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class TimeEntryController {

  private final TimeEntryService service;

  @PostMapping("/api/v1/employees/{employeeId}/time-entries")
  @ResponseStatus(HttpStatus.CREATED)
  public TimeEntry create(
      @PathVariable String employeeId, @Valid @RequestBody TimeEntryRequest request) {
    return service.create(parseId(employeeId), request);
  }

  @GetMapping("/api/v1/employees/{employeeId}/time-entries")
  public TimeEntryPage listForEmployee(
      @PathVariable String employeeId,
      @RequestParam(required = false) String tag,
      @RequestParam(required = false) String from,
      @RequestParam(required = false) String to,
      @RequestParam(defaultValue = "0") int limit,
      @RequestParam(defaultValue = "0") int offset) {
    return listPage(parseId(employeeId), tag, from, to, limit, offset);
  }

  @GetMapping("/api/v1/time-entries")
  public TimeEntryPage list(
      @RequestParam(required = false) UUID employeeId,
      @RequestParam(required = false) String tag,
      @RequestParam(required = false) String from,
      @RequestParam(required = false) String to,
      @RequestParam(defaultValue = "0") int limit,
      @RequestParam(defaultValue = "0") int offset) {
    if (employeeId == null && (tag == null || tag.isBlank()))
      throw DomainErrors.invalidQuery("employeeId or tag is required.");
    return listPage(employeeId, tag, from, to, limit, offset);
  }

  @GetMapping("/api/v1/time-entries/summary")
  public TimeEntrySummary summary(
      @RequestParam(required = false) UUID employeeId,
      @RequestParam(required = false) String tag,
      @RequestParam(required = false) String from,
      @RequestParam(required = false) String to) {
    return service.summary(employeeId, tag, optional(from), optional(to));
  }

  @GetMapping("/api/v1/time-entries/monthly-summary")
  public TimeEntryMonthlySummary monthlySummary(
      @RequestParam(required = false) UUID employeeId,
      @RequestParam(required = false) String tag,
      @RequestParam String fromMonth,
      @RequestParam String toMonth) {
    return service.monthlySummary(
        employeeId, tag, requiredMonth(fromMonth, "fromMonth"), requiredMonth(toMonth, "toMonth"));
  }

  @PutMapping("/api/v1/time-entries/{id}")
  public TimeEntry update(@PathVariable UUID id, @Valid @RequestBody TimeEntryRequest request) {
    return service.update(id, request);
  }

  @DeleteMapping("/api/v1/time-entries/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void delete(@PathVariable UUID id) {
    service.delete(id);
  }

  private TimeEntryPage listPage(
      UUID employeeId, String tag, String from, String to, int limit, int offset) {
    if (limit < 0 || offset < 0)
      throw DomainErrors.invalidQuery("limit and offset must be non-negative integers.");
    return service.list(employeeId, tag, optional(from), optional(to), limit, offset);
  }

  private Instant optional(String value) {
    return value == null || value.isBlank() ? null : service.parse(value);
  }

  private YearMonth requiredMonth(String value, String parameterName) {
    try {
      return YearMonth.parse(value.trim());
    } catch (RuntimeException error) {
      throw DomainErrors.invalidQuery(parameterName + " must use YYYY-MM format.");
    }
  }

  private UUID parseId(String value) {
    try {
      return UUID.fromString(value);
    } catch (IllegalArgumentException error) {
      throw DomainErrors.invalidEmployeeId();
    }
  }
}

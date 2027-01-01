package com.shreyasks.employeemanagement.expense;

import com.shreyasks.employeemanagement.exception.DomainErrors;
import com.shreyasks.employeemanagement.http.EmployeeAccess;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.time.LocalDate;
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
public class ExpenseController {

  private final ExpenseService service;

  @PostMapping("/api/v1/employees/{employeeId}/expenses")
  @ResponseStatus(HttpStatus.CREATED)
  public Expense create(
      @PathVariable String employeeId,
      @Valid @RequestBody ExpenseRequest request,
      HttpServletRequest servletRequest) {
    return service.create(parseId(employeeId), actorEmployeeId(servletRequest), request);
  }

  @GetMapping("/api/v1/employees/{employeeId}/expenses")
  public ExpensePage listForEmployee(
      @PathVariable String employeeId,
      @RequestParam(required = false) String tag,
      @RequestParam(required = false) String currency,
      @RequestParam(required = false) String from,
      @RequestParam(required = false) String to,
      @RequestParam(defaultValue = "0") int limit,
      @RequestParam(defaultValue = "0") int offset) {
    return listPage(parseId(employeeId), tag, currency, from, to, limit, offset);
  }

  @GetMapping("/api/v1/expenses")
  public ExpensePage list(
      @RequestParam(required = false) UUID employeeId,
      @RequestParam(required = false) String tag,
      @RequestParam(required = false) String currency,
      @RequestParam(required = false) String from,
      @RequestParam(required = false) String to,
      @RequestParam(defaultValue = "0") int limit,
      @RequestParam(defaultValue = "0") int offset) {
    if (employeeId == null && (tag == null || tag.isBlank()))
      throw DomainErrors.invalidQuery("employeeId or tag is required.");
    return listPage(employeeId, tag, currency, from, to, limit, offset);
  }

  @GetMapping("/api/v1/expenses/summary")
  public ExpenseSummary summary(
      @RequestParam(required = false) UUID employeeId,
      @RequestParam(required = false) String tag,
      @RequestParam(required = false) String currency,
      @RequestParam(required = false) String from,
      @RequestParam(required = false) String to) {
    return service.summary(employeeId, tag, currency, optional(from), optional(to));
  }

  @PutMapping("/api/v1/expenses/{id}")
  public Expense update(
      @PathVariable UUID id,
      @Valid @RequestBody ExpenseRequest request,
      HttpServletRequest servletRequest) {
    return service.update(id, actorEmployeeId(servletRequest), request);
  }

  @DeleteMapping("/api/v1/expenses/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void delete(@PathVariable UUID id, HttpServletRequest servletRequest) {
    service.delete(id, actorEmployeeId(servletRequest));
  }

  private ExpensePage listPage(
      UUID employeeId, String tag, String currency, String from, String to, int limit, int offset) {
    if (limit < 0 || offset < 0)
      throw DomainErrors.invalidQuery("limit and offset must be non-negative integers.");
    return service.list(employeeId, tag, currency, optional(from), optional(to), limit, offset);
  }

  private LocalDate optional(String value) {
    return value == null || value.isBlank() ? null : service.date(value);
  }

  private UUID parseId(String value) {
    try {
      return UUID.fromString(value);
    } catch (IllegalArgumentException error) {
      throw DomainErrors.invalidEmployeeId();
    }
  }

  private UUID actorEmployeeId(HttpServletRequest request) {
    return (UUID) request.getAttribute(EmployeeAccess.EMPLOYEE_ATTRIBUTE);
  }
}

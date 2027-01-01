package com.shreyasks.employeemanagement.leave;

import com.shreyasks.employeemanagement.exception.DomainErrors;
import com.shreyasks.employeemanagement.http.EmployeeAccess;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.List;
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
public class LeaveController {

  private final LeaveService service;

  @PostMapping("/api/v1/employees/{employeeId}/leaves")
  @ResponseStatus(HttpStatus.CREATED)
  public Leave create(
      @PathVariable String employeeId,
      @Valid @RequestBody LeaveRequest request,
      HttpServletRequest servletRequest) {
    return service.create(parseId(employeeId), actorEmployeeId(servletRequest), request);
  }

  @GetMapping("/api/v1/employees/{employeeId}/leaves")
  public List<Leave> list(
      @PathVariable String employeeId,
      @RequestParam(required = false) String from,
      @RequestParam(required = false) String to) {
    return service.list(parseId(employeeId), optional(from), optional(to));
  }

  @PutMapping("/api/v1/leaves/{id}")
  public Leave update(
      @PathVariable UUID id,
      @Valid @RequestBody LeaveRequest request,
      HttpServletRequest servletRequest) {
    return service.update(id, actorEmployeeId(servletRequest), request);
  }

  @DeleteMapping("/api/v1/leaves/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void delete(@PathVariable UUID id, HttpServletRequest servletRequest) {
    service.delete(id, actorEmployeeId(servletRequest));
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

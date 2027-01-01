package com.shreyasks.employeemanagement.employee;

import com.shreyasks.employeemanagement.exception.DomainErrors;
import jakarta.validation.Valid;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/employees")
@RequiredArgsConstructor
public class EmployeeController {

  private final EmployeeService service;

  @GetMapping
  public EmployeePage list(
      jakarta.servlet.http.HttpServletRequest servletRequest,
      @RequestParam(name = "q", required = false) String query,
      @RequestParam(required = false) String department,
      @RequestParam(required = false) String status,
      @RequestParam(defaultValue = "0") int limit,
      @RequestParam(defaultValue = "0") int offset) {
    if (limit < 0 || offset < 0)
      throw DomainErrors.invalidQuery("limit and offset must be non-negative integers.");
    UUID employeeId =
        (UUID)
            servletRequest.getAttribute(
                com.shreyasks.employeemanagement.http.EmployeeAccess.EMPLOYEE_ATTRIBUTE);
    if (Boolean.TRUE.equals(
        servletRequest.getAttribute(
            com.shreyasks.employeemanagement.http.InternalApiKeyFilter.MANAGER_ATTRIBUTE))) {
      return service.listManaged(employeeId, query, department, status, limit, offset);
    }
    Employee own = service.get(employeeId);
    return new EmployeePage(
        offset == 0 ? java.util.List.of(own) : java.util.List.of(),
        new com.shreyasks.employeemanagement.http.PageResponse.Pagination(1, 1, offset));
  }

  @GetMapping("/me")
  public Employee me(jakarta.servlet.http.HttpServletRequest request) {
    return service.get(
        (UUID)
            request.getAttribute(
                com.shreyasks.employeemanagement.http.EmployeeAccess.EMPLOYEE_ATTRIBUTE));
  }

  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  public Employee create(
      @Valid @RequestBody EmployeeRequest request,
      jakarta.servlet.http.HttpServletRequest servletRequest) {
    UUID managerId =
        (UUID)
            servletRequest.getAttribute(
                com.shreyasks.employeemanagement.http.EmployeeAccess.EMPLOYEE_ATTRIBUTE);
    return service.createManaged(managerId, request);
  }

  @GetMapping("/{id}")
  public Employee get(@PathVariable String id) {
    return service.get(parseId(id));
  }

  @PutMapping("/{id}")
  public Employee update(
      @PathVariable String id,
      @Valid @RequestBody EmployeeRequest request,
      jakarta.servlet.http.HttpServletRequest servletRequest) {
    UUID managerId =
        (UUID)
            servletRequest.getAttribute(
                com.shreyasks.employeemanagement.http.EmployeeAccess.EMPLOYEE_ATTRIBUTE);
    return service.updateManaged(managerId, parseId(id), request);
  }

  @DeleteMapping("/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void delete(@PathVariable String id) {
    service.delete(parseId(id));
  }

  @PutMapping("/{id}/identity")
  public Employee linkIdentity(@PathVariable String id, @RequestBody Map<String, String> request) {
    return service.linkIdentity(parseId(id), request.get("identityUserId"));
  }

  @DeleteMapping("/{id}/identity")
  public Employee unlinkIdentity(@PathVariable String id) {
    return service.unlinkIdentity(parseId(id));
  }

  private UUID parseId(String value) {
    try {
      return UUID.fromString(value);
    } catch (IllegalArgumentException error) {
      throw DomainErrors.invalidEmployeeId();
    }
  }
}

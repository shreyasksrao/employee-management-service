package com.shreyasks.employeemanagement.employee;

import com.shreyasks.employeemanagement.exception.ApiException;
import com.shreyasks.employeemanagement.exception.ApiErrorCode;
import com.shreyasks.employeemanagement.exception.DomainErrors;
import com.shreyasks.employeemanagement.http.EmployeeAccess;
import com.shreyasks.employeemanagement.http.InternalApiKeyFilter;
import com.shreyasks.employeemanagement.http.PageResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Platform-administrator operations for employee records. */
@RestController
@RequestMapping("/api/v1/admin/employees")
@RequiredArgsConstructor
public class EmployeeAdminController {

  private static final int MAX_AUDIT_PAGE_SIZE = 100;

  private final EmployeeService service;

  @GetMapping
  public EmployeePage list(
      HttpServletRequest request,
      @RequestParam(name = "q", required = false) String query,
      @RequestParam(required = false) String department,
      @RequestParam(required = false) String status,
      @RequestParam(defaultValue = "0") int limit,
      @RequestParam(defaultValue = "0") int offset) {
    requireAdmin(request);
    if (limit < 0 || offset < 0) {
      throw DomainErrors.invalidQuery("limit and offset must be non-negative integers.");
    }
    return service.list(query, department, status, limit, offset);
  }

  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  public EmployeeAdminCorrectionResponse create(
      @Valid @RequestBody EmployeeAdminCreateRequest creation, HttpServletRequest request) {
    requireAdmin(request);
    String actor = (String) request.getAttribute(EmployeeAccess.SUBJECT_ATTRIBUTE);
    String requestId = request.getHeader("X-Request-ID");
    return service.createAsAdmin(creation, actor, requestId);
  }

  @GetMapping("/{id}")
  public Employee get(@PathVariable String id, HttpServletRequest request) {
    requireAdmin(request);
    return service.get(parseId(id));
  }

  @PutMapping("/{id}")
  public EmployeeAdminCorrectionResponse correct(
      @PathVariable String id,
      @Valid @RequestBody EmployeeAdminCorrectionRequest correction,
      HttpServletRequest request) {
    requireAdmin(request);
    String actor = (String) request.getAttribute(EmployeeAccess.SUBJECT_ATTRIBUTE);
    String requestId = request.getHeader("X-Request-ID");
    return service.correctAsAdmin(parseId(id), correction, actor, requestId);
  }

  @GetMapping("/{id}/audit")
  public PageResponse<EmployeeAdminAuditEntry> audit(
      @PathVariable String id,
      @RequestParam(defaultValue = "50") int limit,
      @RequestParam(defaultValue = "0") int offset,
      HttpServletRequest request) {
    requireAdmin(request);
    if (limit < 1 || offset < 0) {
      throw DomainErrors.invalidQuery("limit must be positive and offset must be non-negative.");
    }
    return service.adminAudit(parseId(id), Math.min(limit, MAX_AUDIT_PAGE_SIZE), offset);
  }

  private UUID parseId(String value) {
    try {
      return UUID.fromString(value);
    } catch (IllegalArgumentException error) {
      throw DomainErrors.invalidEmployeeId();
    }
  }

  private void requireAdmin(HttpServletRequest request) {
    if (!Boolean.TRUE.equals(request.getAttribute(InternalApiKeyFilter.ADMIN_ATTRIBUTE))) {
      throw new ApiException(ApiErrorCode.FORBIDDEN, "The platform_admin role is required.");
    }
  }
}

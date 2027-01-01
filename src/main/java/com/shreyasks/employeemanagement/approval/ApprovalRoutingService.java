package com.shreyasks.employeemanagement.approval;

import com.shreyasks.employeemanagement.employee.EmployeeRepository;
import com.shreyasks.employeemanagement.exception.ApiErrorCode;
import com.shreyasks.employeemanagement.exception.DomainErrors;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class ApprovalRoutingService {

  private final EmployeeRepository employees;

  @Value("${employee.approvals.default-approver-id:}")
  private String configuredDefaultApprover;

  public UUID approverFor(UUID employeeId, UUID submitterEmployeeId) {
    UUID manager = employees.nearestManager(employeeId, submitterEmployeeId);
    if (isEligible(manager, employeeId, submitterEmployeeId)) return manager;

    if (configuredDefaultApprover == null || configuredDefaultApprover.isBlank()) {
      throw DomainErrors.of(ApiErrorCode.APPROVER_NOT_CONFIGURED);
    }

    UUID fallback;
    try {
      fallback = UUID.fromString(configuredDefaultApprover.trim());
    } catch (IllegalArgumentException error) {
      throw DomainErrors.invalidReference();
    }
    if (!employees.isEligibleApprover(fallback)
        || !isEligible(fallback, employeeId, submitterEmployeeId)) {
      throw DomainErrors.of(ApiErrorCode.APPROVER_NOT_CONFIGURED);
    }
    return fallback;
  }

  private boolean isEligible(UUID candidate, UUID employeeId, UUID submitterEmployeeId) {
    return candidate != null && !candidate.equals(employeeId) && !candidate.equals(submitterEmployeeId);
  }
}

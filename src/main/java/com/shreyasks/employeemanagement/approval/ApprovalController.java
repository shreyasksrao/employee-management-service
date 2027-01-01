package com.shreyasks.employeemanagement.approval;

import com.shreyasks.employeemanagement.http.EmployeeAccess;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class ApprovalController {

  private final ApprovalService service;

  @GetMapping("/api/v1/approvals")
  public List<ApprovalItem> pending(HttpServletRequest request) {
    return service.pendingFor(employeeId(request));
  }

  @PostMapping("/api/v1/approvals/{resourceType}/{id}")
  public ApprovalDecisionResult decide(
      HttpServletRequest request,
      @PathVariable String resourceType,
      @PathVariable UUID id,
      @Valid @RequestBody ApprovalDecisionRequest decision) {
    return service.decide(resourceType, id, employeeId(request), decision);
  }

  private UUID employeeId(HttpServletRequest request) {
    return (UUID) request.getAttribute(EmployeeAccess.EMPLOYEE_ATTRIBUTE);
  }
}

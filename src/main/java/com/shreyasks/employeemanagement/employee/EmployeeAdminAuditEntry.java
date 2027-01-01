package com.shreyasks.employeemanagement.employee;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class EmployeeAdminAuditEntry {

  private UUID id;

  private UUID employeeId;

  private String actorSubject;

  private String action;

  private String reason;

  /** Field names only; values are intentionally omitted to minimize sensitive audit data. */
  private List<String> changedFields;

  private String requestId;

  private Instant createdAt;
}

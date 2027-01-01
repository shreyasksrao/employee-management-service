package com.shreyasks.employeemanagement.leave;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import com.shreyasks.employeemanagement.approval.ApprovalStatus;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class Leave {

  private UUID id;

  private UUID employeeId;

  private LocalDate startDate;

  private LocalDate endDate;

  private String leaveType;

  private String reason;

  private Instant createdAt;

  private Instant updatedAt;

  private ApprovalStatus approvalStatus;

  private UUID submittedByEmployeeId;

  private UUID approverEmployeeId;

  private Instant submittedAt;

  private UUID reviewedByEmployeeId;

  private Instant reviewedAt;

  private String reviewComment;
}

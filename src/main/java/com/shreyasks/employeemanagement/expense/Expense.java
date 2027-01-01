package com.shreyasks.employeemanagement.expense;

import java.math.BigDecimal;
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
public class Expense {

  private UUID id;

  private UUID employeeId;

  private LocalDate expenseDate;

  private BigDecimal amount;

  private String currency;

  private String description;

  private String expenseTag;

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

package com.shreyasks.employeemanagement.feedback;

import java.time.Instant;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class Feedback {

  private UUID id;

  private UUID employeeId;

  private String employeeName;

  private String employeeCode;

  private UUID managerId;

  private String managerName;

  private String managerCode;

  private UUID reviewerEmployeeId;

  private String reviewerName;

  private String reviewerCode;

  private String category;

  private String subject;

  private String prompt;

  private String status;

  private String responseMessage;

  private Instant createdAt;

  private Instant submittedAt;
}

package com.shreyasks.employeemanagement.approval;

import java.util.UUID;

public record ApprovalContext(
    UUID id,
    String resourceType,
    UUID employeeId,
    UUID submittedByEmployeeId,
    UUID approverEmployeeId,
    ApprovalStatus status) {}

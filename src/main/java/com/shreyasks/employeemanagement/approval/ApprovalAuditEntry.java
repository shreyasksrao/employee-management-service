package com.shreyasks.employeemanagement.approval;

import java.time.Instant;
import java.util.UUID;

public record ApprovalAuditEntry(
    UUID id,
    String resourceType,
    UUID resourceId,
    UUID employeeId,
    UUID actorEmployeeId,
    ApprovalStatus fromStatus,
    ApprovalStatus toStatus,
    String comment,
    Instant createdAt) {}

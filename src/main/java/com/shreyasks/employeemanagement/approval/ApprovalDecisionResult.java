package com.shreyasks.employeemanagement.approval;

import java.util.UUID;

public record ApprovalDecisionResult(String resourceType, UUID resourceId, ApprovalStatus status) {}

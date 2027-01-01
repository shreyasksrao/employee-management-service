package com.shreyasks.employeemanagement.approval;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record ApprovalItem(
    UUID id,
    String resourceType,
    UUID employeeId,
    String employeeName,
    String employeeCode,
    LocalDate startDate,
    LocalDate endDate,
    String category,
    String description,
    BigDecimal amount,
    String currency,
    Instant submittedAt) {}

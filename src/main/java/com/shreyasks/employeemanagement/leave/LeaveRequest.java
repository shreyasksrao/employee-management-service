package com.shreyasks.employeemanagement.leave;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record LeaveRequest(
    @NotBlank String startDate,
    @NotBlank String endDate,
    @NotBlank @Size(max = 64) String leaveType,
    @NotBlank @Size(max = 2000) String reason) {}

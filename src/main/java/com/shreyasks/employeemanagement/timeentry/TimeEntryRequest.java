package com.shreyasks.employeemanagement.timeentry;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record TimeEntryRequest(
    @NotBlank String startTime,
    @NotBlank String endTime,
    @NotBlank @Size(max = 2000) String workDescription,
    @NotBlank @Size(max = 64) String workTag) {}

package com.shreyasks.employeemanagement.worktag;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record WorkTagRequest(
    @NotBlank @Size(max = 64) String name, @Size(max = 255) String description) {}

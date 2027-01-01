package com.shreyasks.employeemanagement.location;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.DayOfWeek;
import java.util.List;

/** {@code workingDays} is left out where the company's working week applies. */
public record LocationRequest(
    @NotBlank String countryCode,
    @NotBlank @Size(max = 120) String name,
    @Size(min = 1, max = 7) List<@NotNull DayOfWeek> workingDays) {}

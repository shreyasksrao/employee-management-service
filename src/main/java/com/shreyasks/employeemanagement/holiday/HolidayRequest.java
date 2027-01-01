package com.shreyasks.employeemanagement.holiday;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.UUID;

/** With neither {@code countryCode} nor {@code locationId} the holiday is for everyone. */
public record HolidayRequest(
    @NotBlank String date,
    @NotBlank @Size(max = 120) String name,
    String countryCode,
    UUID locationId) {}

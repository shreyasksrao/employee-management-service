package com.shreyasks.employeemanagement.location;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.DayOfWeek;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** A place people work from. Without {@code workingDays} it follows the company's working week. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record Location(
    UUID id,
    String countryCode,
    String name,
    List<DayOfWeek> workingDays,
    Instant createdAt,
    Instant updatedAt) {}

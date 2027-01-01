package com.shreyasks.employeemanagement.holiday;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** For everyone, or only for one country or one location. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record Holiday(
    UUID id,
    LocalDate date,
    String name,
    String countryCode,
    UUID locationId,
    Instant createdAt,
    Instant updatedAt) {}

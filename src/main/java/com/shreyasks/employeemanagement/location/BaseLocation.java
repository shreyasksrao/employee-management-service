package com.shreyasks.employeemanagement.location;

import java.time.LocalDate;
import java.util.UUID;

/** Where an employee is based from a date until their next base location starts. */
public record BaseLocation(
    UUID locationId, String countryCode, String name, LocalDate effectiveFrom) {}

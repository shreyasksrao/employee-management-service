package com.shreyasks.employeemanagement.location;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** An employee's whole base location history, with a recorded justification. */
public record BaseLocationsRequest(
    @NotBlank @Size(min = 10, max = 500) String reason,
    @NotNull @Size(max = 100) List<@NotNull @Valid Entry> baseLocations) {

  public record Entry(@NotNull UUID locationId, @NotNull LocalDate effectiveFrom) {}
}

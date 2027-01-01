package com.shreyasks.employeemanagement.holiday;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;

/** One year's holidays for one region, as uploaded from a JSON file. See {@link HolidayRequest}. */
public record HolidayImportRequest(
    @NotNull @Min(2000) @Max(2100) Integer year,
    String countryCode,
    UUID locationId,
    @NotEmpty @Size(max = 366) List<@NotNull @Valid Entry> holidays) {

  public record Entry(@NotBlank String date, @NotBlank @Size(max = 120) String name) {}
}

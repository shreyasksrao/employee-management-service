package com.shreyasks.employeemanagement.employee;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/** A full, validated employee replacement with an explicit operational justification. */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class EmployeeAdminCorrectionRequest {

  @NotBlank
  @Size(min = 10, max = 500)
  private String reason;

  @NotNull private Instant expectedUpdatedAt;

  @NotNull @Valid private EmployeeRequest employee;
}

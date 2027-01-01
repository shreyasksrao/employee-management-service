package com.shreyasks.employeemanagement.employee;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/** A new employee record created by a platform administrator, with a recorded justification. */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class EmployeeAdminCreateRequest {

  @NotBlank
  @Size(min = 10, max = 500)
  private String reason;

  @NotNull @Valid private EmployeeRequest employee;

  /** Their base location from the hire date on, if known. */
  private UUID baseLocationId;
}

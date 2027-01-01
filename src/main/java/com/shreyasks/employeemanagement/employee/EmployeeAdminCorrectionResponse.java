package com.shreyasks.employeemanagement.employee;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class EmployeeAdminCorrectionResponse {

  private Employee employee;

  private EmployeeAdminAuditEntry audit;
}

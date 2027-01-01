package com.shreyasks.employeemanagement.employee;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.shreyasks.employeemanagement.location.BaseLocation;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
@JsonInclude(JsonInclude.Include.NON_NULL)
public class Employee {

  private UUID id;

  private String identityUserId;

  private String employeeCode;

  private String firstName;

  private String lastName;

  private String email;

  private String phone;

  private String department;

  private String title;

  private UUID managerId;

  private String employmentType;

  private String status;

  private LocalDate hireDate;

  private List<String> skillTags;

  private EmergencyContact emergencyContact;

  private Instant createdAt;

  private Instant updatedAt;

  /** Where the employee is based today; read only, see the location package. */
  private BaseLocation baseLocation;
}

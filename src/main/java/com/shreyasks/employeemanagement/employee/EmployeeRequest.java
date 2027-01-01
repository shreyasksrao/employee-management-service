package com.shreyasks.employeemanagement.employee;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

public record EmployeeRequest(
    @NotBlank @Size(max = 128) String employeeCode,
    @NotBlank @Size(max = 120) String firstName,
    @NotBlank @Size(max = 120) String lastName,
    @NotBlank @Email @Size(max = 320) String email,
    @Size(max = 64) String phone,
    @NotBlank @Size(max = 120) String department,
    @NotBlank @Size(max = 160) String title,
    UUID managerId,
    String employmentType,
    String status,
    LocalDate hireDate,
    List<@Size(max = 64) String> skillTags,
    @Valid EmergencyContact emergencyContact) {
  public Employee normalized() {
    return normalized(
        "full_time",
        "active",
        Set.of("full_time", "part_time", "contractor", "intern"),
        Set.of("active", "on_leave", "terminated"));
  }

  public EmployeeRequest withManagerId(UUID parentId) {
    return new EmployeeRequest(
        employeeCode,
        firstName,
        lastName,
        email,
        phone,
        department,
        title,
        parentId,
        employmentType,
        status,
        hireDate,
        skillTags,
        emergencyContact);
  }

  public Employee normalized(
      String defaultEmploymentType,
      String defaultStatus,
      Set<String> allowedEmploymentTypes,
      Set<String> allowedStatuses) {
    if (hireDate == null) {
      throw new IllegalArgumentException("hireDate must use YYYY-MM-DD");
    }
    String type = blank(employmentType) ? defaultEmploymentType : employmentType.trim();
    String normalizedStatus = blank(status) ? defaultStatus : status.trim();
    if (!allowedEmploymentTypes.contains(type)) {
      throw new IllegalArgumentException("employmentType is not configured: " + type);
    }
    if (!allowedStatuses.contains(normalizedStatus)) {
      throw new IllegalArgumentException("status is not configured: " + normalizedStatus);
    }
    LinkedHashMap<String, String> uniqueTags = new LinkedHashMap<>();
    if (skillTags != null) {
      skillTags.stream()
          .filter(value -> value != null && !value.isBlank())
          .map(String::trim)
          .forEach(value -> uniqueTags.putIfAbsent(value.toLowerCase(Locale.ROOT), value));
    }
    List<String> tags = List.copyOf(uniqueTags.values());
    if (tags.size() > 50) {
      throw new IllegalArgumentException("skillTags must contain at most 50 items");
    }
    EmergencyContact contact =
        emergencyContact == null
            ? null
            : new EmergencyContact(
                blankToNull(emergencyContact.getName()),
                blankToNull(emergencyContact.getPhone()),
                blankToNull(emergencyContact.getRelationship()));
    if (contact != null
        && (blank(contact.getName())
            || blank(contact.getPhone())
            || blank(contact.getRelationship()))) {
      throw new IllegalArgumentException(
          "emergencyContact name, phone, and relationship are required");
    }
    return new Employee(
        null,
        null,
        employeeCode.trim(),
        firstName.trim(),
        lastName.trim(),
        email.trim().toLowerCase(Locale.ROOT),
        blankToNull(phone),
        department.trim(),
        title.trim(),
        managerId,
        type,
        normalizedStatus,
        hireDate,
        tags,
        contact,
        null,
        null,
        null);
  }

  private static boolean blank(String value) {
    return value == null || value.isBlank();
  }

  private static String blankToNull(String value) {
    return blank(value) ? null : value.trim();
  }
}

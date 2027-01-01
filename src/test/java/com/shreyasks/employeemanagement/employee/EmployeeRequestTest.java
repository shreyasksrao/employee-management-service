package com.shreyasks.employeemanagement.employee;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

class EmployeeRequestTest {

  @Test
  void appliesGoServiceDefaultsAndNormalizesFields() {
    Employee value =
        new EmployeeRequest(
                " EMP-1 ",
                " Jane ",
                " Doe ",
                "JANE@EXAMPLE.COM",
                " 123 ",
                " Engineering ",
                " Developer ",
                null,
                null,
                null,
                LocalDate.of(2026, 1, 1),
                List.of("Backend", "backend", " "),
                null)
            .normalized();
    assertThat(value.getEmployeeCode()).isEqualTo("EMP-1");
    assertThat(value.getEmail()).isEqualTo("jane@example.com");
    assertThat(value.getEmploymentType()).isEqualTo("full_time");
    assertThat(value.getStatus()).isEqualTo("active");
    assertThat(value.getSkillTags()).containsExactly("Backend");
  }
}

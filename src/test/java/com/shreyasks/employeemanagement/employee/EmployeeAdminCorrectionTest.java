package com.shreyasks.employeemanagement.employee;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.shreyasks.employeemanagement.configuration.PlatformConfiguration;
import com.shreyasks.employeemanagement.exception.ApiException;
import com.shreyasks.employeemanagement.location.BaseLocationRepository;
import com.shreyasks.employeemanagement.location.LocationRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class EmployeeAdminCorrectionTest {

  private static final UUID EMPLOYEE_ID = UUID.fromString("8a1cbd20-2ad2-42f7-b1a6-bad82be57981");
  private static final Instant UPDATED_AT = Instant.parse("2026-10-01T10:15:30Z");
  private final EmployeeRepository repository = mock(EmployeeRepository.class);
  private final PlatformConfiguration configuration = new PlatformConfiguration();
  private EmployeeService service;

  @BeforeEach
  void setUp() {
    var options = new PlatformConfiguration.Employee();
    options.setDefaultEmploymentType("full_time");
    options.setDefaultStatus("active");
    var fullTime = new PlatformConfiguration.Option();
    fullTime.setValue("full_time");
    options.setEmploymentTypes(List.of(fullTime));
    var active = new PlatformConfiguration.Option();
    active.setValue("active");
    options.setStatuses(List.of(active));
    configuration.setEmployee(options);
    service =
        new EmployeeService(
            repository,
            configuration,
            mock(LocationRepository.class),
            mock(BaseLocationRepository.class));
  }

  @Test
  void normalizesAndAuditsAnAdminCorrectionWithoutStoringFieldValuesInAudit() {
    Employee current = employee("old@example.com", "Engineering", UPDATED_AT);
    Employee updated = employee("new@example.com", "Support", UPDATED_AT.plusSeconds(1));
    when(repository.find(EMPLOYEE_ID)).thenReturn(current);
    when(repository.updateAdmin(
            eq(EMPLOYEE_ID), org.mockito.ArgumentMatchers.any(), eq(UPDATED_AT)))
        .thenReturn(updated);
    when(repository.appendAdminAudit(
            eq(EMPLOYEE_ID),
            eq("admin-subject"),
            eq("employee.corrected"),
            eq("Verified data from HR records"),
            eq(List.of("email", "department")),
            eq("req-123")))
        .thenReturn(
            new EmployeeAdminAuditEntry(
                UUID.randomUUID(),
                EMPLOYEE_ID,
                "admin-subject",
                "employee.corrected",
                "Verified data from HR records",
                List.of("email", "department"),
                "req-123",
                Instant.now()));

    var response =
        service.correctAsAdmin(
            EMPLOYEE_ID,
            correction("NEW@EXAMPLE.COM", "Support", UPDATED_AT),
            "admin-subject",
            "req-123");

    assertThat(response.getEmployee()).isSameAs(updated);
    assertThat(response.getAudit().getChangedFields()).containsExactly("email", "department");
    verify(repository)
        .appendAdminAudit(
            eq(EMPLOYEE_ID),
            eq("admin-subject"),
            eq("employee.corrected"),
            eq("Verified data from HR records"),
            eq(List.of("email", "department")),
            eq("req-123"));
  }

  @Test
  void rejectsAStaleCorrectionBeforeChangingOrAuditingAnything() {
    when(repository.find(EMPLOYEE_ID))
        .thenReturn(employee("old@example.com", "Engineering", UPDATED_AT));

    assertThatThrownBy(
            () ->
                service.correctAsAdmin(
                    EMPLOYEE_ID,
                    correction("new@example.com", "Support", UPDATED_AT.minusSeconds(1)),
                    "admin-subject",
                    "req-123"))
        .isInstanceOf(ApiException.class)
        .satisfies(
            error ->
                assertThat(((ApiException) error).getCode()).isEqualTo("stale_employee_record"));

    verify(repository, never())
        .updateAdmin(
            org.mockito.ArgumentMatchers.any(),
            org.mockito.ArgumentMatchers.any(),
            org.mockito.ArgumentMatchers.any());
    verify(repository, never())
        .appendAdminAudit(
            org.mockito.ArgumentMatchers.any(),
            org.mockito.ArgumentMatchers.anyString(),
            org.mockito.ArgumentMatchers.anyString(),
            org.mockito.ArgumentMatchers.anyString(),
            anyList(),
            org.mockito.ArgumentMatchers.any());
  }

  @Test
  void refusesToMoveAnEmployeeUnderTheirOwnReport() {
    UUID reportId = UUID.fromString("d15f82d4-1e97-4bb5-a126-2854ff00f8c2");
    when(repository.find(EMPLOYEE_ID))
        .thenReturn(employee("old@example.com", "Engineering", UPDATED_AT));
    when(repository.exists(reportId)).thenReturn(true);
    when(repository.isInSubtree(EMPLOYEE_ID, reportId)).thenReturn(true);

    assertThatThrownBy(
            () ->
                service.correctAsAdmin(
                    EMPLOYEE_ID,
                    correction("new@example.com", "Support", UPDATED_AT, reportId),
                    "admin-subject",
                    "req-123"))
        .isInstanceOf(ApiException.class)
        .satisfies(
            error ->
                assertThat(((ApiException) error).getCode())
                    .isEqualTo("invalid_manager_assignment"));

    verify(repository, never())
        .updateAdmin(
            org.mockito.ArgumentMatchers.any(),
            org.mockito.ArgumentMatchers.any(),
            org.mockito.ArgumentMatchers.any());
  }

  @Test
  void createsTheFirstEmployeeWithoutAManagerAndAuditsPopulatedFieldNames() {
    Employee created = employee("first@example.com", "Engineering", UPDATED_AT);
    when(repository.create(org.mockito.ArgumentMatchers.any())).thenReturn(created);
    List<String> populated =
        List.of(
            "employeeCode",
            "firstName",
            "lastName",
            "email",
            "department",
            "title",
            "employmentType",
            "status",
            "hireDate");
    when(repository.appendAdminAudit(
            eq(EMPLOYEE_ID),
            eq("admin-subject"),
            eq("employee.created"),
            eq("Initial administrator record"),
            eq(populated),
            eq("req-9")))
        .thenReturn(
            new EmployeeAdminAuditEntry(
                UUID.randomUUID(),
                EMPLOYEE_ID,
                "admin-subject",
                "employee.created",
                "Initial administrator record",
                populated,
                "req-9",
                Instant.now()));

    var response =
        service.createAsAdmin(
            new EmployeeAdminCreateRequest(
                "  Initial administrator record  ",
                correction("FIRST@EXAMPLE.COM", "Engineering", UPDATED_AT).getEmployee(),
                        null),
            "admin-subject",
            "req-9");

    assertThat(response.getEmployee()).isSameAs(created);
    var stored = org.mockito.ArgumentCaptor.forClass(Employee.class);
    verify(repository).create(stored.capture());
    assertThat(stored.getValue().getEmail()).isEqualTo("first@example.com");
    assertThat(stored.getValue().getManagerId()).isNull();
    verify(repository, never()).exists(org.mockito.ArgumentMatchers.any());
  }

  @Test
  void rejectsAdminCreateWithUnknownManagerOrShortReasonBeforeWriting() {
    UUID unknownManager = UUID.fromString("0f6c7d0e-6a1a-4f43-9f55-5e3f3c1e2d11");
    when(repository.exists(unknownManager)).thenReturn(false);

    assertThatThrownBy(
            () ->
                service.createAsAdmin(
                    new EmployeeAdminCreateRequest(
                        "Initial administrator record",
                        correction("a@example.com", "Ops", UPDATED_AT, unknownManager)
                            .getEmployee(),
                        null),
                    "admin-subject",
                    null))
        .isInstanceOf(ApiException.class);
    assertThatThrownBy(
            () ->
                service.createAsAdmin(
                    new EmployeeAdminCreateRequest(
                        "   short   ",
                        correction("a@example.com", "Ops", UPDATED_AT).getEmployee(),
                        null),
                    "admin-subject",
                    null))
        .isInstanceOf(ApiException.class);
    assertThatThrownBy(
            () ->
                service.createAsAdmin(
                    new EmployeeAdminCreateRequest(
                        "Initial administrator record",
                        correction("a@example.com", "Ops", UPDATED_AT).getEmployee(),
                        null),
                    " ",
                    null))
        .isInstanceOf(ApiException.class);

    verify(repository, never()).create(org.mockito.ArgumentMatchers.any());
  }

  private EmployeeAdminCorrectionRequest correction(
      String email, String department, Instant expectedUpdatedAt) {
    return correction(email, department, expectedUpdatedAt, null);
  }

  private EmployeeAdminCorrectionRequest correction(
      String email, String department, Instant expectedUpdatedAt, UUID managerId) {
    return new EmployeeAdminCorrectionRequest(
        "Verified data from HR records",
        expectedUpdatedAt,
        new EmployeeRequest(
            "EMP-1",
            "Jane",
            "Doe",
            email,
            null,
            department,
            "Developer",
            managerId,
            "full_time",
            "active",
            LocalDate.of(2024, 1, 15),
            List.of(),
            null));
  }

  private Employee employee(String email, String department, Instant updatedAt) {
    return new Employee(
        EMPLOYEE_ID,
        null,
        "EMP-1",
        "Jane",
        "Doe",
        email,
        "",
        department,
        "Developer",
        null,
        "full_time",
        "active",
        LocalDate.of(2024, 1, 15),
        null,
        null,
        UPDATED_AT.minusSeconds(100),
        updatedAt,
        null);
  }
}

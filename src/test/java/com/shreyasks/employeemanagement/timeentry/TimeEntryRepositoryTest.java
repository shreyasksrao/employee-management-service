package com.shreyasks.employeemanagement.timeentry;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.shreyasks.employeemanagement.exception.ApiErrorCode;
import com.shreyasks.employeemanagement.exception.ApiException;
import com.shreyasks.employeemanagement.location.WorkCalendars;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

class TimeEntryRepositoryTest {

  private static final UUID EMPLOYEE = UUID.randomUUID();
  private static final UUID ATTENDANCE = UUID.randomUUID();

  private final NamedParameterJdbcTemplate jdbc = mock(NamedParameterJdbcTemplate.class);
  private final WorkCalendars calendars = mock(WorkCalendars.class);
  private final TimeEntryRepository repository =
      new TimeEntryRepository(
          jdbc,
          new AttendanceRepository(jdbc),
          TimeEntryTestConfiguration.indiaTime(),
          calendars);

  @BeforeEach
  void anEmptyDay() {
    when(jdbc.queryForObject(anyString(), anyMap(), eq(Boolean.class))).thenReturn(false);
    when(jdbc.queryForObject(contains("FROM employee_attendance"), anyMap(), eq(UUID.class)))
        .thenReturn(ATTENDANCE);
    when(jdbc.update(contains("UPDATE employee_attendance"), anyMap())).thenReturn(1);
    workedHours(8);
  }

  @Test
  void workEarlyInTheMorningBelongsToTheLocalDayAndMonth() {
    // 02:00-04:00 on 1 August in India, still 31 July in UTC.
    repository.create(EMPLOYEE, entry("2026-07-31T20:30:00Z", "2026-07-31T22:30:00Z"));

    verify(jdbc)
        .queryForObject(
            contains("FROM employee_attendance WHERE employee_id"),
            eq(Map.of("employeeId", EMPLOYEE, "date", LocalDate.parse("2026-08-01"))),
            eq(UUID.class));
    verify(jdbc)
        .update(contains("dirty_months"), eq(Map.of("entryMonth", LocalDate.parse("2026-08-01"))));
  }

  @Test
  void neverBindsInstantsBecauseThePostgresqlDriverRejectsThem() {
    Instant from = Instant.parse("2026-07-31T18:30:00Z");
    Instant to = Instant.parse("2026-08-31T18:30:00Z");
    repository.create(EMPLOYEE, entry("2026-08-03T03:30:00Z", "2026-08-03T11:30:00Z"));
    repository.list(EMPLOYEE, "", from, to, 50, 0);
    repository.summary(EMPLOYEE, "", from, to);
    repository.rebuildMonthlyAggregation(LocalDate.parse("2026-08-01"));

    assertThat(mockingDetails(jdbc).getInvocations())
        .flatExtracting(call -> java.util.Arrays.asList(call.getArguments()))
        .filteredOn(Map.class::isInstance)
        .flatExtracting(parameters -> ((Map<?, ?>) parameters).values())
        .isNotEmpty()
        .doesNotHaveAnyElementsOfTypes(Instant.class);
  }

  @Test
  void rejectsWorkOnADayOfApprovedLeave() {
    when(jdbc.queryForObject(contains("employee_leaves"), anyMap(), eq(Boolean.class)))
        .thenReturn(true);

    assertError(
        ApiErrorCode.TIME_ENTRY_ON_LEAVE, entry("2026-08-03T03:30:00Z", "2026-08-03T11:30:00Z"));
    verify(jdbc, never()).update(anyString(), anyMap());
  }

  @Test
  void allowsWeekendWorkInsideALeaveRange() {
    when(jdbc.queryForObject(contains("employee_leaves"), anyMap(), eq(Boolean.class)))
        .thenReturn(true);
    when(calendars.isDayOff(EMPLOYEE, LocalDate.of(2026, 8, 2))).thenReturn(true);

    assertThat(
            repository.create(EMPLOYEE, entry("2026-08-02T03:30:00Z", "2026-08-02T11:30:00Z")))
        .isNotNull();
  }

  @Test
  void rejectsADayAddingUpToMoreThan24Hours() {
    workedHours(25);

    assertError(
        ApiErrorCode.TIME_ENTRY_DAY_LIMIT, entry("2026-08-03T03:30:00Z", "2026-08-03T11:30:00Z"));
  }

  private void assertError(ApiErrorCode code, TimeEntry entry) {
    assertThatThrownBy(() -> repository.create(EMPLOYEE, entry))
        .isInstanceOf(ApiException.class)
        .hasMessage(code.description());
  }

  private void workedHours(long hours) {
    when(jdbc.queryForObject(contains("total_worked_milliseconds"), anyMap(), eq(Long.class)))
        .thenReturn(hours * 3_600_000);
  }

  private static TimeEntry entry(String start, String end) {
    return new TimeEntry(
        null, null, Instant.parse(start), Instant.parse(end), "Work", "feature", null, null);
  }
}

package com.shreyasks.employeemanagement.attendance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.shreyasks.employeemanagement.attendance.MonthlyAttendanceRepository.Person;
import com.shreyasks.employeemanagement.attendance.MonthlyAttendanceRepository.Worked;
import com.shreyasks.employeemanagement.configuration.BusinessTime;
import com.shreyasks.employeemanagement.configuration.PlatformConfiguration;
import com.shreyasks.employeemanagement.holiday.HolidayRepository;
import com.shreyasks.employeemanagement.location.BaseLocationRepository;
import com.shreyasks.employeemanagement.location.WorkCalendars;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.EnumSet;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class MonthlyAttendanceServiceTest {

  private static final UUID ID = UUID.randomUUID();
  // 01:30 on Thursday 13 August in India, still the 12th in UTC.
  private static final Clock CLOCK =
      Clock.fixed(Instant.parse("2026-08-12T20:00:00Z"), ZoneOffset.UTC);

  private final MonthlyAttendanceRepository repository = mock(MonthlyAttendanceRepository.class);
  private final HolidayRepository holidays = mock(HolidayRepository.class);
  private final PlatformConfiguration configuration = new PlatformConfiguration();

  MonthlyAttendanceServiceTest() {
    configuration.getUi().setTimezone("Asia/Kolkata");
    configuration
        .getLeave()
        .setWorkingDays(List.copyOf(EnumSet.range(DayOfWeek.MONDAY, DayOfWeek.FRIDAY)));
  }

  @Test
  void todayAndLaterAreNeverAbsent() {
    person("active", "2026-08-05", null);
    worked("2026-08-13", 5);

    assertStatus(4, AttendanceStatus.NOT_EMPLOYED);
    assertStatus(5, AttendanceStatus.ABSENT);
    assertStatus(12, AttendanceStatus.ABSENT);
    assertStatus(13, AttendanceStatus.UPCOMING);
    assertStatus(14, AttendanceStatus.UPCOMING);
    assertStatus(15, AttendanceStatus.WEEKEND);

    worked("2026-08-13", 8);
    assertStatus(13, AttendanceStatus.PRESENT);
  }

  @Test
  void aTerminatedEmployeeIsNotAbsentAfterTheirLastWork() {
    person("terminated", "2024-01-15", "2026-08-06");
    worked("2026-08-06", 4);

    assertStatus(5, AttendanceStatus.ABSENT);
    assertStatus(6, AttendanceStatus.HALF_DAY);
    assertStatus(7, AttendanceStatus.NOT_EMPLOYED);
  }

  @Test
  void hoursAndWorkingDaysAreSettings() {
    person("active", "2024-01-15", null);
    worked("2026-08-08", 6);
    configuration.getAttendance().setFullDayHours(6);
    configuration.getLeave().setWorkingDays(List.of(DayOfWeek.SATURDAY));
    assertStatus(8, AttendanceStatus.PRESENT);
    assertStatus(7, AttendanceStatus.WEEKEND);

    configuration.getAttendance().setHalfDayHours(7);
    assertThatThrownBy(this::service).hasMessageContaining("APP_ATTENDANCE_HALF_DAY_HOURS");
    configuration.getAttendance().setHalfDayHours(4);
    configuration.getLeave().setWorkingDays(List.of());
    assertThatThrownBy(this::service).hasMessageContaining("APP_WORKING_DAYS");
  }

  private void person(String status, String hired, String lastWorked) {
    when(repository.employee(ID))
        .thenReturn(
            List.of(
                new Person(
                    ID, "E-1", "Asha", "Rao", "Operations", status, LocalDate.parse(hired),
                    lastWorked == null ? null : LocalDate.parse(lastWorked))));
  }

  private void worked(String date, int hours) {
    when(repository.worked(any(), any(), any()))
        .thenReturn(List.of(new Worked(ID, LocalDate.parse(date), hours * 3_600_000L)));
  }

  private MonthlyAttendanceService service() {
    return new MonthlyAttendanceService(
        repository,
        new WorkCalendars(mock(BaseLocationRepository.class), holidays, configuration),
        new BusinessTime(configuration),
        CLOCK,
        configuration);
  }

  private void assertStatus(int day, AttendanceStatus expected) {
    assertThat(service().month(ID, YearMonth.of(2026, 8)).days().get(day - 1).status())
        .as("August " + day)
        .isEqualTo(expected);
  }
}

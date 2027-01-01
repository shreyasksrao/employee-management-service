package com.shreyasks.employeemanagement.attendance;

import com.shreyasks.employeemanagement.attendance.MonthlyAttendanceRepository.ApprovedLeave;
import com.shreyasks.employeemanagement.attendance.MonthlyAttendanceRepository.Person;
import com.shreyasks.employeemanagement.attendance.MonthlyAttendanceRepository.Worked;
import com.shreyasks.employeemanagement.configuration.BusinessTime;
import com.shreyasks.employeemanagement.configuration.PlatformConfiguration;
import com.shreyasks.employeemanagement.exception.DomainErrors;
import com.shreyasks.employeemanagement.location.WorkCalendar;
import com.shreyasks.employeemanagement.location.WorkCalendars;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Gives every calendar day one status, from recorded work, approved leave, and the holidays and
 * working days at the employee's base location. Nothing is stored, so a late work entry, approval or holiday shows at once.
 */
@Service
public class MonthlyAttendanceService {

  private static final double MILLISECONDS_PER_HOUR = 3_600_000.0;
  private static final String TERMINATED = "terminated";

  private final MonthlyAttendanceRepository repository;
  private final WorkCalendars calendars;
  private final BusinessTime businessTime;
  private final Clock clock;
  private final double fullDayHours;
  private final double halfDayHours;

  public MonthlyAttendanceService(
      MonthlyAttendanceRepository repository,
      WorkCalendars calendars,
      BusinessTime businessTime,
      Clock clock,
      PlatformConfiguration configuration) {
    this.repository = repository;
    this.calendars = calendars;
    this.businessTime = businessTime;
    this.clock = clock;
    this.fullDayHours = configuration.getAttendance().getFullDayHours();
    this.halfDayHours = configuration.getAttendance().getHalfDayHours();
    if (!(halfDayHours > 0 && halfDayHours <= fullDayHours && fullDayHours <= 24)) {
      throw new IllegalStateException(
          "APP_ATTENDANCE_HALF_DAY_HOURS must be above 0 and not more than "
              + "APP_ATTENDANCE_FULL_DAY_HOURS, which must not be more than 24.");
    }
  }

  @Transactional(readOnly = true)
  public AttendanceMonth month(UUID employeeId, YearMonth month) {
    List<Person> people = repository.employee(employeeId);
    if (people.isEmpty()) throw DomainErrors.employeeNotFound();
    return months(people, month).getFirst();
  }

  /** The manager's reports, leaving out anyone who was not employed at all in the month. */
  @Transactional(readOnly = true)
  public List<AttendanceMonth> team(UUID managerId, YearMonth month) {
    return months(repository.team(managerId), month).stream()
        .filter(
            person ->
                person.days().stream()
                    .anyMatch(day -> day.status() != AttendanceStatus.NOT_EMPLOYED))
        .toList();
  }

  private List<AttendanceMonth> months(List<Person> people, YearMonth month) {
    if (people.isEmpty()) return List.of();
    LocalDate first = month.atDay(1);
    LocalDate last = month.atEndOfMonth();
    LocalDate today = businessTime.dateOf(clock.instant());
    List<UUID> ids = people.stream().map(Person::id).toList();
    Map<UUID, WorkCalendar> workCalendars = calendars.between(ids, first, last);
    Map<UUID, Map<LocalDate, Long>> worked =
        repository.worked(ids, first, last).stream()
            .collect(
                Collectors.groupingBy(
                    Worked::employeeId, Collectors.toMap(Worked::date, Worked::milliseconds)));
    Map<UUID, List<ApprovedLeave>> leaves =
        repository.approvedLeaves(ids, first, last).stream()
            .collect(Collectors.groupingBy(ApprovedLeave::employeeId));
    return people.stream()
        .map(
            person -> {
              Map<LocalDate, Long> hours = worked.getOrDefault(person.id(), Map.of());
              List<ApprovedLeave> approved = leaves.getOrDefault(person.id(), List.of());
              List<AttendanceDay> days =
                  first
                      .datesUntil(last.plusDays(1))
                      .map(
                          date ->
                              day(
                                  person,
                                  date,
                                  today,
                                  hours.getOrDefault(date, 0L) / MILLISECONDS_PER_HOUR,
                                  approved,
                                  workCalendars.get(person.id())))
                      .toList();
              return new AttendanceMonth(
                  person.id(),
                  person.code(),
                  person.firstName(),
                  person.lastName(),
                  person.department(),
                  days,
                  AttendanceTotals.of(days));
            })
        .toList();
  }

  private AttendanceDay day(
      Person person,
      LocalDate date,
      LocalDate today,
      double hours,
      List<ApprovedLeave> leaves,
      WorkCalendar calendar) {
    boolean workingDay = calendar.isWorkingDay(date);
    String holiday = calendar.holidayName(date);
    if (!employed(person, date)) {
      return new AttendanceDay(date, AttendanceStatus.NOT_EMPLOYED, hours, null, null, workingDay);
    }
    // A day off stays a day off, also inside a leave range or with work on it.
    if (holiday != null) {
      return new AttendanceDay(date, AttendanceStatus.HOLIDAY, hours, null, holiday, workingDay);
    }
    if (!workingDay) {
      return new AttendanceDay(date, AttendanceStatus.WEEKEND, hours, null, null, workingDay);
    }
    for (ApprovedLeave leave : leaves) {
      if (!date.isBefore(leave.start()) && !date.isAfter(leave.end())) {
        return new AttendanceDay(date, AttendanceStatus.LEAVE, hours, leave.type(), null, workingDay);
      }
    }
    return new AttendanceDay(date, workStatus(date, today, hours), hours, null, null, workingDay);
  }

  private AttendanceStatus workStatus(LocalDate date, LocalDate today, double hours) {
    if (hours >= fullDayHours) return AttendanceStatus.PRESENT;
    if (!date.isBefore(today)) return AttendanceStatus.UPCOMING;
    return hours >= halfDayHours ? AttendanceStatus.HALF_DAY : AttendanceStatus.ABSENT;
  }

  /** There is no leaving date, so a terminated employee's last recorded work stands in for it. */
  private static boolean employed(Person person, LocalDate date) {
    if (date.isBefore(person.hireDate())) return false;
    return !TERMINATED.equalsIgnoreCase(person.status())
        || (person.lastWorked() != null && !date.isAfter(person.lastWorked()));
  }
}

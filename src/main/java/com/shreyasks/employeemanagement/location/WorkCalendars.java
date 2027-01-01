package com.shreyasks.employeemanagement.location;

import com.shreyasks.employeemanagement.configuration.PlatformConfiguration;
import com.shreyasks.employeemanagement.holiday.Holiday;
import com.shreyasks.employeemanagement.holiday.HolidayRepository;
import com.shreyasks.employeemanagement.location.BaseLocationRepository.Period;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/** Tells which days each employee works, for attendance and for leave. */
@Component
public class WorkCalendars {

  private final BaseLocationRepository baseLocations;
  private final HolidayRepository holidays;
  private final Set<DayOfWeek> companyWorkingDays;

  public WorkCalendars(
      BaseLocationRepository baseLocations,
      HolidayRepository holidays,
      PlatformConfiguration configuration) {
    this.baseLocations = baseLocations;
    this.holidays = holidays;
    this.companyWorkingDays = Set.copyOf(configuration.getLeave().getWorkingDays());
    if (companyWorkingDays.isEmpty()) {
      throw new IllegalStateException("APP_WORKING_DAYS must name at least one day.");
    }
  }

  /** A calendar for each employee, valid for the dates from {@code from} to {@code to}. */
  public Map<UUID, WorkCalendar> between(
      Collection<UUID> employeeIds, LocalDate from, LocalDate to) {
    Map<UUID, List<Period>> periods =
        baseLocations.periodsUntil(employeeIds, to).stream()
            .collect(Collectors.groupingBy(Period::employeeId));
    Map<LocalDate, List<Holiday>> byDate =
        holidays.between(from, to).stream().collect(Collectors.groupingBy(Holiday::date));
    return employeeIds.stream()
        .distinct()
        .collect(
            Collectors.toMap(
                Function.identity(),
                id ->
                    new WorkCalendar(
                        periods.getOrDefault(id, List.of()), byDate, companyWorkingDays)));
  }

  public boolean isDayOff(UUID employeeId, LocalDate date) {
    WorkCalendar calendar = between(List.of(employeeId), date, date).get(employeeId);
    return !calendar.isWorkingDay(date) || calendar.holidayName(date) != null;
  }
}

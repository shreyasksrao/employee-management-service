package com.shreyasks.employeemanagement.location;

import com.shreyasks.employeemanagement.holiday.Holiday;
import com.shreyasks.employeemanagement.location.BaseLocationRepository.Period;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/** One employee's working days and holidays, at the base location they had on each date. */
public final class WorkCalendar {

  private final List<Period> newestFirst;
  private final Map<LocalDate, List<Holiday>> holidays;
  private final Collection<DayOfWeek> companyWorkingDays;

  WorkCalendar(
      List<Period> newestFirst,
      Map<LocalDate, List<Holiday>> holidays,
      Collection<DayOfWeek> companyWorkingDays) {
    this.newestFirst = newestFirst;
    this.holidays = holidays;
    this.companyWorkingDays = companyWorkingDays;
  }

  /** The weekday alone: true also on a holiday. */
  public boolean isWorkingDay(LocalDate date) {
    Period base = baseOn(date);
    return (base == null || base.workingDays() == null ? companyWorkingDays : base.workingDays())
        .contains(date.getDayOfWeek());
  }

  /** The holiday's name or null. A location's own name wins over the country's and the general one. */
  public String holidayName(LocalDate date) {
    Period base = baseOn(date);
    return holidays.getOrDefault(date, List.of()).stream()
        .filter(holiday -> appliesAt(holiday, base))
        .max(Comparator.comparingInt(WorkCalendar::precision))
        .map(Holiday::name)
        .orElse(null);
  }

  private Period baseOn(LocalDate date) {
    for (Period period : newestFirst) {
      if (!period.from().isAfter(date)) return period;
    }
    return null;
  }

  private static boolean appliesAt(Holiday holiday, Period base) {
    if (holiday.locationId() != null) {
      return base != null && holiday.locationId().equals(base.locationId());
    }
    return holiday.countryCode() == null
        || (base != null && holiday.countryCode().equals(base.countryCode()));
  }

  private static int precision(Holiday holiday) {
    return holiday.locationId() != null ? 2 : holiday.countryCode() != null ? 1 : 0;
  }
}

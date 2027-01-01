package com.shreyasks.employeemanagement.configuration;

import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import org.springframework.stereotype.Component;

/**
 * Calendar days and months in the organization's time zone ({@code app.ui.timezone}).
 *
 * <p>Instants are stored in UTC; this decides which working day and month they belong to. An
 * unknown zone stops the service from starting.
 */
@Component
public class BusinessTime {

  private final ZoneId zone;

  public BusinessTime(PlatformConfiguration configuration) {
    this.zone = ZoneId.of(configuration.getUi().getTimezone());
  }

  public ZoneId zone() {
    return zone;
  }

  public LocalDate dateOf(Instant instant) {
    return instant.atZone(zone).toLocalDate();
  }

  public YearMonth monthOf(Instant instant) {
    return YearMonth.from(instant.atZone(zone));
  }

  public Instant startOf(YearMonth month) {
    return month.atDay(1).atStartOfDay(zone).toInstant();
  }
}

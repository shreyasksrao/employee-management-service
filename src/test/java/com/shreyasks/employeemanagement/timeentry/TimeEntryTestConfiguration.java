package com.shreyasks.employeemanagement.timeentry;

import com.shreyasks.employeemanagement.configuration.BusinessTime;
import com.shreyasks.employeemanagement.configuration.PlatformConfiguration;
import java.time.DayOfWeek;
import java.util.EnumSet;
import java.util.List;

final class TimeEntryTestConfiguration {

  private TimeEntryTestConfiguration() {}

  static PlatformConfiguration india() {
    PlatformConfiguration configuration = new PlatformConfiguration();
    configuration.getUi().setTimezone("Asia/Kolkata");
    configuration.getPagination().setDefaultPageSize(50);
    configuration.getPagination().setMaxPageSize(100);
    configuration
        .getLeave()
        .setWorkingDays(
            List.copyOf(EnumSet.range(DayOfWeek.MONDAY, DayOfWeek.FRIDAY)));
    return configuration;
  }

  static BusinessTime indiaTime() {
    return new BusinessTime(india());
  }
}

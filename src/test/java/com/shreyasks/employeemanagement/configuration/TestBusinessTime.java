package com.shreyasks.employeemanagement.configuration;

/** India's time zone, for tests that do not start the service. */
public final class TestBusinessTime {

  private TestBusinessTime() {}

  public static BusinessTime india() {
    PlatformConfiguration configuration = new PlatformConfiguration();
    configuration.getUi().setTimezone("Asia/Kolkata");
    return new BusinessTime(configuration);
  }
}

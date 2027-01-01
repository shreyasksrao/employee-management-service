package com.shreyasks.employeemanagement.configuration;

import java.time.DayOfWeek;
import java.util.ArrayList;
import java.util.List;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Public, non-secret application configuration shared with the platform UI.
 *
 * <p>Values are loaded from the {@code app} section of application.yml and can be overridden using
 * Spring's normal profile or environment mechanisms.
 */
@Data
@ConfigurationProperties(prefix = "app")
public class PlatformConfiguration {

  private Ui ui = new Ui();

  private Pagination pagination = new Pagination();

  private Employee employee = new Employee();

  private Leave leave = new Leave();

  private Expense expense = new Expense();

  private TimeEntry timeEntry = new TimeEntry();

  private Attendance attendance = new Attendance();

  private Feedback feedback = new Feedback();

  private Features features = new Features();

  @Data
  public static class Ui {
    private String applicationName;
    private String subtitle;
    private String locale;
    private String timezone;
    private String dateFormat;
    private String dateTimeFormat;
  }

  @Data
  public static class Pagination {
    private int defaultPageSize;
    private int maxPageSize;
    private List<Integer> pageSizeOptions = new ArrayList<>();
  }

  @Data
  public static class Employee {
    private String defaultEmploymentType;
    private List<Option> employmentTypes = new ArrayList<>();
    private String defaultStatus;
    private List<Option> statuses = new ArrayList<>();
  }

  @Data
  public static class Leave {
    private String defaultType;
    private List<Option> types = new ArrayList<>();
    private List<DayOfWeek> workingDays = new ArrayList<>();
    private int defaultRangeDays;
  }

  @Data
  public static class Expense {
    private String defaultCurrency;
    private List<Option> currencies = new ArrayList<>();
    private List<Option> tags = new ArrayList<>();
    private int defaultRangeDays;
  }

  @Data
  public static class TimeEntry {
    private int defaultStartHour;
    private int defaultDurationMinutes;
    private int maxDurationHours = 16;
    private int defaultRangeDays;
  }

  /** Recorded hours that make a working day a full or a half day. */
  @Data
  public static class Attendance {
    private double fullDayHours = 8;
    private double halfDayHours = 4;
  }

  @Data
  public static class Features {
    private boolean identityAdministration;
    private boolean leaveManagement;
    private boolean timeEntries;
    private boolean expenseTracking;
    private boolean analytics;

    private boolean feedback;

    private boolean payrollStatements;
  }

  @Data
  public static class Feedback {
    private List<Option> categories = new ArrayList<>();
  }

  @Data
  public static class Option {
    private String value;
    private String label;
  }
}

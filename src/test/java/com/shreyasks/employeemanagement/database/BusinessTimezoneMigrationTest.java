package com.shreyasks.employeemanagement.database;

import static org.assertj.core.api.Assertions.assertThat;

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

/** Runs V17 on a real PostgreSQL that already holds attendance derived from UTC dates. */
class BusinessTimezoneMigrationTest {

  @Test
  void movesExistingDaysToTheBusinessCalendarWithoutChangingTimes() throws Exception {
    try (EmbeddedPostgres postgres = EmbeddedPostgres.start()) {
      flyway(postgres, "16").migrate();
      JdbcTemplate jdbc = new JdbcTemplate(postgres.getPostgresDatabase());
      UUID employee =
          jdbc.queryForObject(
              "INSERT INTO employees (employee_code, first_name, last_name, email, department, "
                  + "title, employment_type, status, hire_date) VALUES ('E1', 'A', 'B', 'a@b.test', "
                  + "'Ops', 'Lead', 'full_time', 'active', '2020-01-01') RETURNING id",
              UUID.class);
      // 31 July in UTC: 09:00-17:00 in India that day, and 02:00-04:00 on 1 August.
      UUID attendance =
          jdbc.queryForObject(
              "INSERT INTO employee_attendance (employee_id, attendance_date, check_in_at, "
                  + "check_out_at, total_worked_milliseconds, work_entry_count, source) VALUES "
                  + "(?, '2026-07-31', '2026-07-31T03:30:00Z', '2026-07-31T22:30:00Z', 36000000, 2, "
                  + "'LEGACY_DERIVED') RETURNING id",
              UUID.class,
              employee);
      insertEntry(jdbc, attendance, employee, "2026-07-31T03:30:00Z", "2026-07-31T11:30:00Z");
      insertEntry(jdbc, attendance, employee, "2026-07-31T20:30:00Z", "2026-07-31T22:30:00Z");
      // 23:00 UTC on 4 August only: the old day must disappear.
      UUID emptied =
          jdbc.queryForObject(
              "INSERT INTO employee_attendance (employee_id, attendance_date, check_in_at, "
                  + "check_out_at, total_worked_milliseconds, work_entry_count, source) VALUES "
                  + "(?, '2026-08-04', '2026-08-04T23:00:00Z', '2026-08-05T00:00:00Z', 3600000, 1, "
                  + "'WORK_ENTRY_DERIVED') RETURNING id",
              UUID.class,
              employee);
      insertEntry(jdbc, emptied, employee, "2026-08-04T23:00:00Z", "2026-08-05T00:00:00Z");

      flyway(postgres, "17").migrate();

      List<Map<String, Object>> days =
          jdbc.queryForList(
              "SELECT attendance_date::text AS day, total_worked_milliseconds / 3600000 AS hours, "
                  + "work_entry_count AS entries, source FROM employee_attendance ORDER BY 1");
      assertThat(days)
          .containsExactly(
              Map.of("day", "2026-07-31", "hours", 8L, "entries", 1L, "source", "LEGACY_DERIVED"),
              Map.of("day", "2026-08-01", "hours", 2L, "entries", 1L, "source", "LEGACY_DERIVED"),
              Map.of(
                  "day", "2026-08-05", "hours", 1L, "entries", 1L, "source", "WORK_ENTRY_DERIVED"));
      assertThat(
              jdbc.queryForObject(
                  "SELECT COUNT(*) FROM employee_work_entries AS entry JOIN employee_attendance AS day "
                      + "ON day.id = entry.attendance_id WHERE day.attendance_date = "
                      + "(entry.start_time AT TIME ZONE 'Asia/Kolkata')::date",
                  Long.class))
          .isEqualTo(3);
      assertThat(
              jdbc.queryForList(
                  "SELECT entry_month::text FROM employee_monthly_time_entry_aggregation_dirty_months "
                      + "ORDER BY 1",
                  String.class))
          .containsExactly("2026-07-01", "2026-08-01");
    }
  }

  private static void insertEntry(
      JdbcTemplate jdbc, UUID attendance, UUID employee, String start, String end) {
    jdbc.update(
        "INSERT INTO employee_work_entries (attendance_id, employee_id, start_time, end_time, "
            + "work_description, work_tag) VALUES (?, ?, ?::timestamptz, ?::timestamptz, 'Work', 'ops')",
        attendance,
        employee,
        start,
        end);
  }

  private static Flyway flyway(EmbeddedPostgres postgres, String target) {
    return Flyway.configure()
        .dataSource(postgres.getPostgresDatabase())
        .locations("classpath:db/migration")
        .placeholders(Map.of("businessTimezone", "Asia/Kolkata"))
        .target(target)
        .load();
  }
}

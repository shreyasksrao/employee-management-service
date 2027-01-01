package com.shreyasks.employeemanagement.timeentry;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class AttendanceRepository {

  private static final double MILLISECONDS_PER_HOUR = 3_600_000.0;

  private final NamedParameterJdbcTemplate jdbc;

  List<AttendanceRecord> list(UUID employeeId, LocalDate from, LocalDate to) {
    StringBuilder sql =
        new StringBuilder(
            "SELECT id, employee_id, attendance_date, check_in_at, check_out_at, "
                + "total_worked_milliseconds, work_entry_count, source, created_at, updated_at "
                + "FROM employee_attendance WHERE attendance_date >= :from "
                + "AND attendance_date <= :to");
    Map<String, Object> parameters = new HashMap<>();
    parameters.put("from", from);
    parameters.put("to", to);
    if (employeeId != null) {
      sql.append(" AND employee_id = :employeeId");
      parameters.put("employeeId", employeeId);
    }
    sql.append(" ORDER BY attendance_date, employee_id");
    return jdbc.query(sql.toString(), parameters, (result, row) -> toRecord(result));
  }

  UUID lockOrCreate(UUID employeeId, LocalDate date, java.time.Instant start, java.time.Instant end) {
    jdbc.update(
        "INSERT INTO employee_attendance "
            + "(employee_id, attendance_date, check_in_at, check_out_at, "
            + "total_worked_milliseconds, work_entry_count, source) "
            + "VALUES (:employeeId, :date, :start, :end, :duration, 1, 'WORK_ENTRY_DERIVED') "
            + "ON CONFLICT (employee_id, attendance_date) DO NOTHING",
        Map.of(
            "employeeId",
            employeeId,
            "date",
            date,
            "start",
            TimeEntryRepository.timestamp(start),
            "end",
            TimeEntryRepository.timestamp(end),
            "duration",
            end.toEpochMilli() - start.toEpochMilli()));
    return jdbc.queryForObject(
        "SELECT id FROM employee_attendance "
            + "WHERE employee_id = :employeeId AND attendance_date = :date FOR UPDATE",
        Map.of("employeeId", employeeId, "date", date),
        UUID.class);
  }

  void recompute(UUID attendanceId) {
    int updated =
        jdbc.update(
            "UPDATE employee_attendance AS attendance SET "
                + "check_in_at = summary.first_start, "
                + "check_out_at = summary.last_end, "
                + "total_worked_milliseconds = summary.total_worked_milliseconds, "
                + "work_entry_count = summary.work_entry_count, "
                + "source = 'WORK_ENTRY_DERIVED', updated_at = now() "
                + "FROM (SELECT MIN(start_time) AS first_start, MAX(end_time) AS last_end, "
                + "SUM(EXTRACT(EPOCH FROM (end_time - start_time)) * 1000)::bigint "
                + "AS total_worked_milliseconds, COUNT(*) AS work_entry_count "
                + "FROM employee_work_entries WHERE attendance_id = :attendanceId) AS summary "
                + "WHERE attendance.id = :attendanceId AND summary.work_entry_count > 0",
            Map.of("attendanceId", attendanceId));
    if (updated == 0) {
      jdbc.update(
          "DELETE FROM employee_attendance WHERE id = :attendanceId",
          Map.of("attendanceId", attendanceId));
    }
  }

  private AttendanceRecord toRecord(ResultSet result) throws SQLException {
    return new AttendanceRecord(
        result.getObject("id", UUID.class),
        result.getObject("employee_id", UUID.class),
        result.getObject("attendance_date", LocalDate.class),
        result.getTimestamp("check_in_at").toInstant(),
        result.getTimestamp("check_out_at").toInstant(),
        result.getLong("total_worked_milliseconds") / MILLISECONDS_PER_HOUR,
        result.getLong("work_entry_count"),
        result.getString("source"),
        result.getTimestamp("created_at").toInstant(),
        result.getTimestamp("updated_at").toInstant());
  }
}

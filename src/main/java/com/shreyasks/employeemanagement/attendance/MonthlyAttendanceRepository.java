package com.shreyasks.employeemanagement.attendance;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class MonthlyAttendanceRepository {

  private static final String PERSON =
      "SELECT e.id, e.employee_code, e.first_name, e.last_name, e.department, e.status, "
          + "e.hire_date, (SELECT MAX(a.attendance_date) FROM employee_attendance a "
          + "WHERE a.employee_id = e.id) AS last_worked FROM employees e ";

  private final NamedParameterJdbcTemplate jdbc;

  List<Person> employee(UUID id) {
    return jdbc.query(
        PERSON + "WHERE e.id = :id", Map.of("id", id), (result, row) -> person(result));
  }

  /** Every direct and indirect report, without the manager. */
  List<Person> team(UUID managerId) {
    return jdbc.query(
        "WITH RECURSIVE team(id) AS (SELECT id FROM employees WHERE manager_id = :managerId "
            + "UNION SELECT r.id FROM employees r JOIN team t ON r.manager_id = t.id) "
            + PERSON
            + "WHERE e.id IN (SELECT id FROM team) AND e.id <> :managerId "
            + "ORDER BY e.first_name, e.last_name, e.employee_code",
        Map.of("managerId", managerId),
        (result, row) -> person(result));
  }

  List<Worked> worked(Collection<UUID> employeeIds, LocalDate from, LocalDate to) {
    return jdbc.query(
        "SELECT employee_id, attendance_date, total_worked_milliseconds FROM employee_attendance "
            + "WHERE employee_id IN (:ids) AND attendance_date BETWEEN :from AND :to",
        Map.of("ids", employeeIds, "from", from, "to", to),
        (result, row) ->
            new Worked(
                result.getObject("employee_id", UUID.class),
                result.getObject("attendance_date", LocalDate.class),
                result.getLong("total_worked_milliseconds")));
  }

  List<ApprovedLeave> approvedLeaves(Collection<UUID> employeeIds, LocalDate from, LocalDate to) {
    return jdbc.query(
        "SELECT employee_id, start_date, end_date, leave_type FROM employee_leaves "
            + "WHERE employee_id IN (:ids) AND approval_status = 'APPROVED' "
            + "AND start_date <= :to AND end_date >= :from ORDER BY start_date, id",
        Map.of("ids", employeeIds, "from", from, "to", to),
        (result, row) ->
            new ApprovedLeave(
                result.getObject("employee_id", UUID.class),
                result.getObject("start_date", LocalDate.class),
                result.getObject("end_date", LocalDate.class),
                result.getString("leave_type")));
  }

  private static Person person(ResultSet result) throws SQLException {
    return new Person(
        result.getObject("id", UUID.class),
        result.getString("employee_code"),
        result.getString("first_name"),
        result.getString("last_name"),
        result.getString("department"),
        result.getString("status"),
        result.getObject("hire_date", LocalDate.class),
        result.getObject("last_worked", LocalDate.class));
  }

  record Person(
      UUID id,
      String code,
      String firstName,
      String lastName,
      String department,
      String status,
      LocalDate hireDate,
      LocalDate lastWorked) {}

  record Worked(UUID employeeId, LocalDate date, long milliseconds) {}

  record ApprovedLeave(UUID employeeId, LocalDate start, LocalDate end, String type) {}
}

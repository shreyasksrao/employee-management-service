package com.shreyasks.employeemanagement.http;

import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** Ownership is resolved from the trusted identity subject, never from email or user input. */
@Component
@RequiredArgsConstructor
public class EmployeeAccess {
  public static final String EMPLOYEE_ATTRIBUTE = EmployeeAccess.class.getName() + ".employeeId";
  public static final String SUBJECT_ATTRIBUTE = EmployeeAccess.class.getName() + ".subject";
  private final JdbcTemplate jdbc;

  public UUID employeeFor(String subject) {
    List<UUID> ids =
        jdbc.query(
            "SELECT id FROM employees WHERE identity_user_id = ?",
            (rs, row) -> rs.getObject(1, UUID.class),
            subject);
    return ids.size() == 1 ? ids.getFirst() : null;
  }

  /** Returns true only for an employee in the manager's reporting subtree. */
  public boolean manages(UUID manager, UUID employee) {
    if (manager.equals(employee)) return false;
    return Boolean.TRUE.equals(
        jdbc.queryForObject(
            "WITH RECURSIVE team(id) AS ("
                + "SELECT id FROM employees WHERE manager_id = ? "
                + "UNION SELECT e.id FROM employees e JOIN team t ON e.manager_id = t.id) "
                + "SELECT EXISTS (SELECT 1 FROM team WHERE id = ?)",
            Boolean.class,
            manager,
            employee));
  }

  /** Manager scope includes the manager plus every direct and indirect report. */
  public boolean inManagerTree(UUID manager, UUID employee) {
    if (manager.equals(employee)) return true;
    return manages(manager, employee);
  }

  public boolean managesAny(UUID manager, String resource, UUID id) {
    String sql =
        switch (resource) {
          case "expenses" ->
              "SELECT EXISTS (SELECT 1 FROM expenses r WHERE r.id = ? AND r.employee_id IN (";
          case "leaves" ->
              "SELECT EXISTS (SELECT 1 FROM employee_leaves r WHERE r.id = ? AND r.employee_id IN (";
          case "time-entries" ->
              "SELECT EXISTS (SELECT 1 FROM employee_work_entries r "
                  + "WHERE r.id = ? AND r.employee_id IN (";
          default -> throw new IllegalArgumentException("Unsupported resource");
        };
    return Boolean.TRUE.equals(
        jdbc.queryForObject(
            "WITH RECURSIVE team(id) AS ("
                + "SELECT id FROM employees WHERE id = ? "
                + "UNION SELECT e.id FROM employees e JOIN team t ON e.manager_id = t.id) "
                + sql
                + "SELECT id FROM team))",
            Boolean.class,
            manager,
            id));
  }

  /** The manager must be the currently assigned approver, not merely in the reporting tree. */
  public boolean isAssignedApprover(UUID approver, String resource, UUID id) {
    String sql =
        switch (resource) {
          case "leaves" ->
              "SELECT EXISTS (SELECT 1 FROM employee_leaves WHERE id=? "
                  + "AND approver_employee_id=? AND approval_status='PENDING')";
          case "expenses" ->
              "SELECT EXISTS (SELECT 1 FROM expenses WHERE id=? "
                  + "AND approver_employee_id=? AND approval_status='PENDING')";
          default -> throw new IllegalArgumentException("Unsupported approval resource");
        };
    return Boolean.TRUE.equals(jdbc.queryForObject(sql, Boolean.class, id, approver));
  }

  /** A reviewer may access only feedback requests assigned to their own employee record. */
  public boolean hasFeedbackRequest(UUID reviewer, UUID requestId) {
    return Boolean.TRUE.equals(
        jdbc.queryForObject(
            "SELECT EXISTS (SELECT 1 FROM employee_feedback_requests "
                + "WHERE id = ? AND reviewer_employee_id = ?)",
            Boolean.class,
            requestId,
            reviewer));
  }

  public boolean canAssignManager(UUID manager, UUID employeeManager) {
    return employeeManager != null && inManagerTree(manager, employeeManager);
  }

  public boolean owns(UUID employee, String resource, UUID id) {
    String sql =
        switch (resource) {
          case "expenses" -> "SELECT count(*) FROM expenses WHERE employee_id = ? AND id = ?";
          case "leaves" -> "SELECT count(*) FROM employee_leaves WHERE employee_id = ? AND id = ?";
          case "time-entries" ->
              "SELECT count(*) FROM employee_work_entries WHERE employee_id = ? AND id = ?";
          default -> throw new IllegalArgumentException("Unsupported resource");
        };
    return jdbc.queryForObject(sql, Integer.class, employee, id) > 0;
  }
}

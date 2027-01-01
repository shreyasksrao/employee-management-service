package com.shreyasks.employeemanagement.approval;

import com.shreyasks.employeemanagement.exception.ApiErrorCode;
import com.shreyasks.employeemanagement.exception.DomainErrors;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class ApprovalRepository {

  private static final RowMapper<ApprovalContext> CONTEXT_MAPPER =
      (rs, row) ->
          new ApprovalContext(
              rs.getObject("id", UUID.class),
              rs.getString("resource_type"),
              rs.getObject("employee_id", UUID.class),
              rs.getObject("submitted_by_employee_id", UUID.class),
              rs.getObject("approver_employee_id", UUID.class),
              ApprovalStatus.valueOf(rs.getString("approval_status")));

  private static final RowMapper<ApprovalItem> ITEM_MAPPER =
      (rs, row) ->
          new ApprovalItem(
              rs.getObject("id", UUID.class),
              rs.getString("resource_type"),
              rs.getObject("employee_id", UUID.class),
              rs.getString("employee_name"),
              rs.getString("employee_code"),
              rs.getObject("start_date", LocalDate.class),
              rs.getObject("end_date", LocalDate.class),
              rs.getString("category"),
              rs.getString("description"),
              rs.getBigDecimal("amount"),
              rs.getString("currency"),
              instant(rs, "submitted_at"));

  private final NamedParameterJdbcTemplate jdbc;

  public ApprovalContext find(String resourceType, UUID id) {
    String type = normalizedType(resourceType);
    String table = type.equals("LEAVE") ? "employee_leaves" : "expenses";
    return jdbc
        .query(
            "SELECT id, '"
                + type
                + "' AS resource_type, employee_id, submitted_by_employee_id, "
                + "approver_employee_id, approval_status FROM "
                + table
                + " WHERE id=:id",
            Map.of("id", id),
            CONTEXT_MAPPER)
        .stream()
        .findFirst()
        .orElseThrow(
            () ->
                DomainErrors.of(
                    type.equals("LEAVE") ? ApiErrorCode.LEAVE_NOT_FOUND : ApiErrorCode.EXPENSE_NOT_FOUND));
  }

  public List<ApprovalItem> pendingFor(UUID approverEmployeeId) {
    return jdbc.query(
        "SELECT * FROM ("
            + "SELECT l.id, 'LEAVE'::varchar AS resource_type, l.employee_id, "
            + "e.first_name || ' ' || e.last_name AS employee_name, e.employee_code, "
            + "l.start_date, l.end_date, l.leave_type AS category, l.reason AS description, "
            + "NULL::numeric AS amount, NULL::varchar AS currency, l.submitted_at "
            + "FROM employee_leaves l JOIN employees e ON e.id=l.employee_id "
            + "WHERE l.approver_employee_id=:approverId AND l.approval_status='PENDING' "
            + "UNION ALL "
            + "SELECT x.id, 'EXPENSE'::varchar AS resource_type, x.employee_id, "
            + "e.first_name || ' ' || e.last_name AS employee_name, e.employee_code, "
            + "x.expense_date AS start_date, x.expense_date AS end_date, x.expense_tag AS category, "
            + "x.description, x.amount, x.currency, x.submitted_at "
            + "FROM expenses x JOIN employees e ON e.id=x.employee_id "
            + "WHERE x.approver_employee_id=:approverId AND x.approval_status='PENDING'"
            + ") requests ORDER BY submitted_at DESC, id DESC",
        Map.of("approverId", approverEmployeeId),
        ITEM_MAPPER);
  }

  public void appendHistory(
      String resourceType,
      UUID resourceId,
      UUID employeeId,
      UUID actorEmployeeId,
      ApprovalStatus from,
      ApprovalStatus to,
      String comment) {
    jdbc.update(
        "INSERT INTO approval_history "
            + "(resource_type, resource_id, employee_id, actor_employee_id, from_status, to_status, comment) "
            + "VALUES (:type, :resourceId, :employeeId, :actorId, :fromStatus, :toStatus, :comment)",
        new MapSqlParameterSource()
            .addValue("type", normalizedType(resourceType))
            .addValue("resourceId", resourceId)
            .addValue("employeeId", employeeId)
            .addValue("actorId", actorEmployeeId)
            .addValue("fromStatus", from == null ? null : from.name())
            .addValue("toStatus", to.name())
            .addValue("comment", comment));
  }

  private String normalizedType(String resourceType) {
    if (resourceType == null) throw DomainErrors.invalidQuery("resourceType must be leave or expense.");
    return switch (resourceType.trim().toUpperCase(java.util.Locale.ROOT)) {
      case "LEAVE" -> "LEAVE";
      case "EXPENSE" -> "EXPENSE";
      default -> throw DomainErrors.invalidQuery("resourceType must be leave or expense.");
    };
  }

  private static Instant instant(ResultSet rs, String column) throws SQLException {
    OffsetDateTime value = rs.getObject(column, OffsetDateTime.class);
    return value == null ? null : value.toInstant();
  }
}

package com.shreyasks.employeemanagement.leave;

import com.shreyasks.employeemanagement.approval.ApprovalStatus;
import com.shreyasks.employeemanagement.exception.ApiErrorCode;
import com.shreyasks.employeemanagement.exception.DomainErrors;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
@Slf4j
public class LeaveRepository {

  private static final String COLUMNS =
      "id, employee_id, start_date, end_date, leave_type, reason, created_at, updated_at, "
          + "approval_status, submitted_by_employee_id, approver_employee_id, submitted_at, "
          + "reviewed_by_employee_id, reviewed_at, review_comment";

  private static final RowMapper<Leave> MAPPER =
      (result, row) ->
          new Leave(
              result.getObject("id", UUID.class),
              result.getObject("employee_id", UUID.class),
              result.getObject("start_date", LocalDate.class),
              result.getObject("end_date", LocalDate.class),
              result.getString("leave_type"),
              result.getString("reason"),
              instant(result, "created_at"),
              instant(result, "updated_at"),
              ApprovalStatus.valueOf(result.getString("approval_status")),
              result.getObject("submitted_by_employee_id", UUID.class),
              result.getObject("approver_employee_id", UUID.class),
              instant(result, "submitted_at"),
              result.getObject("reviewed_by_employee_id", UUID.class),
              instant(result, "reviewed_at"),
              result.getString("review_comment"));

  private final NamedParameterJdbcTemplate jdbc;

  public Leave create(UUID employeeId, Leave value) {
    try {
      return jdbc.queryForObject(
          "INSERT INTO employee_leaves "
              + "(employee_id,start_date,end_date,leave_type,reason,approval_status,"
              + "submitted_by_employee_id,approver_employee_id,submitted_at) "
              + "VALUES (:employeeId,:startDate,:endDate,:leaveType,:reason,'PENDING',"
              + ":submitterId,:approverId,now()) "
              + "RETURNING "
              + COLUMNS,
          Map.of(
              "employeeId", employeeId,
              "startDate", value.getStartDate(),
              "endDate", value.getEndDate(),
              "leaveType", value.getLeaveType(),
              "reason", value.getReason(),
              "submitterId", value.getSubmittedByEmployeeId(),
              "approverId", value.getApproverEmployeeId()),
          MAPPER);
    } catch (DataIntegrityViolationException error) {
      log.warn("leave_create_constraint_violation employeeId={}", employeeId);
      throw DomainErrors.employeeNotFound();
    }
  }

  public List<Leave> list(UUID employeeId, LocalDate from, LocalDate to) {
    StringBuilder sql =
        new StringBuilder(
            "SELECT " + COLUMNS + " FROM employee_leaves WHERE employee_id=:employeeId");
    Map<String, Object> params = new HashMap<>(Map.of("employeeId", employeeId));
    if (from != null) {
      sql.append(" AND end_date >= :from");
      params.put("from", from);
    }
    if (to != null) {
      sql.append(" AND start_date <= :to");
      params.put("to", to);
    }
    sql.append(" ORDER BY start_date, end_date, id");
    return jdbc.query(sql.toString(), params, MAPPER);
  }

  public Leave find(UUID id) {
    return jdbc
        .query("SELECT " + COLUMNS + " FROM employee_leaves WHERE id=:id", Map.of("id", id), MAPPER)
        .stream()
        .findFirst()
        .orElseThrow(() -> DomainErrors.of(ApiErrorCode.LEAVE_NOT_FOUND));
  }

  public Leave update(UUID id, Leave value, UUID actorEmployeeId) {
    return jdbc
        .query(
            "UPDATE employee_leaves SET start_date=:startDate,end_date=:endDate,"
                + "leave_type=:leaveType,reason=:reason,approval_status='PENDING',"
                + "submitted_by_employee_id=:submitterId,approver_employee_id=:approverId,"
                + "submitted_at=now(),reviewed_by_employee_id=NULL,reviewed_at=NULL,"
                + "review_comment=NULL,updated_at=now() "
                + "WHERE id=:id AND (employee_id=:submitterId OR submitted_by_employee_id=:submitterId) "
                + "RETURNING "
                + COLUMNS,
            Map.of(
                "id", id,
                "startDate", value.getStartDate(),
                "endDate", value.getEndDate(),
                "leaveType", value.getLeaveType(),
                "reason", value.getReason(),
                "submitterId", actorEmployeeId,
                "approverId", value.getApproverEmployeeId()),
            MAPPER)
        .stream()
        .findFirst()
        .orElseThrow(() -> DomainErrors.of(ApiErrorCode.FORBIDDEN));
  }

  public Leave cancel(UUID id, UUID actorEmployeeId) {
    List<Leave> cancelled =
        jdbc.query(
            "UPDATE employee_leaves SET approval_status='CANCELLED',updated_at=now() "
                + "WHERE id=:id AND approval_status='PENDING' "
                + "AND (employee_id=:actorId OR submitted_by_employee_id=:actorId) "
                + "RETURNING "
                + COLUMNS,
            Map.of("id", id, "actorId", actorEmployeeId),
            MAPPER);
    if (!cancelled.isEmpty()) return cancelled.getFirst();
    if (!exists(id)) throw DomainErrors.of(ApiErrorCode.LEAVE_NOT_FOUND);
    throw DomainErrors.of(ApiErrorCode.APPROVAL_CONFLICT);
  }

  public void decide(UUID id, UUID approverEmployeeId, ApprovalStatus status, String comment) {
    int updated =
        jdbc.update(
            "UPDATE employee_leaves SET approval_status=:status,reviewed_by_employee_id=:approverId,"
                + "reviewed_at=now(),review_comment=:comment,updated_at=now() "
                + "WHERE id=:id AND approval_status='PENDING' AND approver_employee_id=:approverId",
            Map.of(
                "status", status.name(), "approverId", approverEmployeeId, "comment", comment, "id", id));
    if (updated == 0) throw DomainErrors.of(ApiErrorCode.APPROVAL_CONFLICT);
  }

  private boolean exists(UUID id) {
    return Boolean.TRUE.equals(
        jdbc.queryForObject(
            "SELECT EXISTS (SELECT 1 FROM employee_leaves WHERE id=:id)",
            Map.of("id", id),
            Boolean.class));
  }

  private static Instant instant(ResultSet result, String column) throws SQLException {
    OffsetDateTime value = result.getObject(column, OffsetDateTime.class);
    return value == null ? null : value.toInstant();
  }
}

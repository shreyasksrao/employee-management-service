package com.shreyasks.employeemanagement.expense;

import com.shreyasks.employeemanagement.approval.ApprovalStatus;
import com.shreyasks.employeemanagement.exception.ApiException;
import com.shreyasks.employeemanagement.exception.ApiErrorCode;
import com.shreyasks.employeemanagement.exception.DomainErrors;
import com.shreyasks.employeemanagement.http.PageResponse;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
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
public class ExpenseRepository {

  private final NamedParameterJdbcTemplate jdbc;

  private static final RowMapper<Expense> MAPPER =
      (rs, row) ->
          new Expense(
              rs.getObject("id", UUID.class),
              rs.getObject("employee_id", UUID.class),
              rs.getObject("expense_date", java.time.LocalDate.class),
              rs.getBigDecimal("amount"),
              rs.getString("currency"),
              rs.getString("description"),
              rs.getString("expense_tag"),
              instant(rs, "created_at"),
              instant(rs, "updated_at"),
              ApprovalStatus.valueOf(rs.getString("approval_status")),
              rs.getObject("submitted_by_employee_id", UUID.class),
              rs.getObject("approver_employee_id", UUID.class),
              instant(rs, "submitted_at"),
              rs.getObject("reviewed_by_employee_id", UUID.class),
              instant(rs, "reviewed_at"),
              rs.getString("review_comment"));

  private static final String COLUMNS =
      "id,employee_id,expense_date,amount,currency,description,expense_tag,created_at,updated_at,"
          + "approval_status,submitted_by_employee_id,approver_employee_id,submitted_at,"
          + "reviewed_by_employee_id,reviewed_at,review_comment";

  public Expense create(UUID employeeId, Expense value) {
    try {
      return jdbc.queryForObject(
          "INSERT INTO expenses "
              + "(employee_id,expense_date,amount,currency,description,expense_tag,approval_status,"
              + "submitted_by_employee_id,approver_employee_id,submitted_at) "
              + "VALUES (:employeeId,:date,:amount,:currency,:description,:tag,'PENDING',"
              + ":submitterId,:approverId,now()) RETURNING "
              + COLUMNS,
          Map.of(
              "employeeId", employeeId,
              "date", value.getExpenseDate(),
              "amount", value.getAmount(),
              "currency", value.getCurrency(),
              "description", value.getDescription(),
              "tag", value.getExpenseTag(),
              "submitterId", value.getSubmittedByEmployeeId(),
              "approverId", value.getApproverEmployeeId()),
          MAPPER);
    } catch (DataIntegrityViolationException error) {
      log.warn("expense_create_constraint_violation employeeId={}", employeeId);
      throw DomainErrors.employeeNotFound();
    }
  }

  public ExpensePage list(
      UUID employeeId,
      String tag,
      String currency,
      java.time.LocalDate from,
      java.time.LocalDate to,
      int limit,
      int offset) {
    FilterSql filter = filter(employeeId, tag, currency, from, to);
    Map<String, Object> params = new HashMap<>(filter.params());
    params.put("limit", limit);
    params.put("offset", offset);
    List<Expense> values =
        jdbc.query(
            "SELECT "
                + COLUMNS
                + " FROM expenses"
                + filter.sql()
                + " ORDER BY expense_date DESC,id DESC LIMIT :limit OFFSET :offset",
            params,
            MAPPER);
    Long total =
        jdbc.queryForObject(
            "SELECT COUNT(*) FROM expenses" + filter.sql(), filter.params(), Long.class);
    return new ExpensePage(
        values, new PageResponse.Pagination(total == null ? 0 : total, limit, offset));
  }

  public Expense find(UUID id) {
    return jdbc
        .query("SELECT " + COLUMNS + " FROM expenses WHERE id=:id", Map.of("id", id), MAPPER)
        .stream()
        .findFirst()
        .orElseThrow(() -> new ApiException(ApiErrorCode.EXPENSE_NOT_FOUND));
  }

  public Expense update(UUID id, Expense value, UUID actorEmployeeId) {
    return jdbc
        .query(
            "UPDATE expenses SET expense_date=:date,amount=:amount,currency=:currency,"
                + "description=:description,expense_tag=:tag,approval_status='PENDING',"
                + "submitted_by_employee_id=:submitterId,approver_employee_id=:approverId,"
                + "submitted_at=now(),reviewed_by_employee_id=NULL,reviewed_at=NULL,"
                + "review_comment=NULL,updated_at=now() "
                + "WHERE id=:id AND (employee_id=:submitterId OR submitted_by_employee_id=:submitterId) "
                + "RETURNING "
                + COLUMNS,
            Map.of(
                "id", id,
                "date", value.getExpenseDate(),
                "amount", value.getAmount(),
                "currency", value.getCurrency(),
                "description", value.getDescription(),
                "tag", value.getExpenseTag(),
                "submitterId", actorEmployeeId,
                "approverId", value.getApproverEmployeeId()),
            MAPPER)
        .stream()
        .findFirst()
        .orElseThrow(() -> new ApiException(ApiErrorCode.FORBIDDEN));
  }

  public Expense cancel(UUID id, UUID actorEmployeeId) {
    List<Expense> cancelled =
        jdbc.query(
            "UPDATE expenses SET approval_status='CANCELLED',updated_at=now() "
                + "WHERE id=:id AND approval_status='PENDING' "
                + "AND (employee_id=:actorId OR submitted_by_employee_id=:actorId) "
                + "RETURNING "
                + COLUMNS,
            Map.of("id", id, "actorId", actorEmployeeId),
            MAPPER);
    if (!cancelled.isEmpty()) return cancelled.getFirst();
    if (!exists(id)) throw new ApiException(ApiErrorCode.EXPENSE_NOT_FOUND);
    throw new ApiException(ApiErrorCode.APPROVAL_CONFLICT);
  }

  public void decide(UUID id, UUID approverEmployeeId, ApprovalStatus status, String comment) {
    int updated =
        jdbc.update(
            "UPDATE expenses SET approval_status=:status,reviewed_by_employee_id=:approverId,"
                + "reviewed_at=now(),review_comment=:comment,updated_at=now() "
                + "WHERE id=:id AND approval_status='PENDING' AND approver_employee_id=:approverId",
            Map.of(
                "status", status.name(), "approverId", approverEmployeeId, "comment", comment, "id", id));
    if (updated == 0) throw new ApiException(ApiErrorCode.APPROVAL_CONFLICT);
  }

  private boolean exists(UUID id) {
    return Boolean.TRUE.equals(
        jdbc.queryForObject(
            "SELECT EXISTS (SELECT 1 FROM expenses WHERE id=:id)",
            Map.of("id", id),
            Boolean.class));
  }

  public ExpenseSummary summary(
      UUID employeeId,
      String tag,
      String currency,
      java.time.LocalDate from,
      java.time.LocalDate to) {
    FilterSql filter = filter(employeeId, tag, currency, from, to);
    filter.sqlBuilder().append(" AND approval_status='APPROVED'");
    Map<String, Object> params = filter.params();
    Map<String, Object> totals =
        jdbc.queryForMap(
            "SELECT COUNT(*)::bigint AS entries,COALESCE(SUM(amount),0) AS amount,"
                + "COUNT(DISTINCT employee_id)::bigint AS employees,"
                + "COUNT(DISTINCT expense_tag)::bigint AS tags FROM expenses"
                + filter.sql(),
            params);
    List<ExpenseSummary.ExpenseTagSummary> byTag =
        jdbc.query(
            "SELECT expense_tag,COUNT(*)::bigint AS entries,"
                + "COALESCE(SUM(amount),0) AS amount FROM expenses"
                + filter.sql()
                + " GROUP BY expense_tag ORDER BY 3 DESC,1",
            params,
            (rs, row) ->
                new ExpenseSummary.ExpenseTagSummary(
                    rs.getString("expense_tag"),
                    rs.getLong("entries"),
                    rs.getBigDecimal("amount")));
    List<ExpenseSummary.ExpenseDaySummary> byDay =
        jdbc.query(
            "SELECT expense_date,COUNT(*)::bigint AS entries,"
                + "COALESCE(SUM(amount),0) AS amount FROM expenses"
                + filter.sql()
                + " GROUP BY expense_date ORDER BY expense_date",
            params,
            (rs, row) ->
                new ExpenseSummary.ExpenseDaySummary(
                    rs.getDate("expense_date").toLocalDate().toString(),
                    rs.getLong("entries"),
                    rs.getBigDecimal("amount")));
    return new ExpenseSummary(
        ((Number) totals.get("entries")).longValue(),
        (java.math.BigDecimal) totals.get("amount"),
        ((Number) totals.get("employees")).longValue(),
        ((Number) totals.get("tags")).longValue(),
        currency,
        byTag,
        byDay);
  }

  private FilterSql filter(
      UUID employeeId,
      String tag,
      String currency,
      java.time.LocalDate from,
      java.time.LocalDate to) {
    StringBuilder sql = new StringBuilder(" WHERE 1=1");
    Map<String, Object> params = new HashMap<>();
    if (employeeId != null) {
      sql.append(" AND employee_id=:employeeId");
      params.put("employeeId", employeeId);
    }
    if (tag != null && !tag.isBlank()) {
      sql.append(" AND expense_tag=:tag");
      params.put("tag", tag);
    }
    if (currency != null && !currency.isBlank()) {
      sql.append(" AND currency=:currency");
      params.put("currency", currency);
    }
    if (from != null) {
      sql.append(" AND expense_date>=:from");
      params.put("from", from);
    }
    if (to != null) {
      sql.append(" AND expense_date<:to");
      params.put("to", to);
    }
    return new FilterSql(sql, params);
  }

  private record FilterSql(StringBuilder sqlBuilder, Map<String, Object> params) {
    String sql() {
      return sqlBuilder.toString();
    }
  }

  private static Instant instant(ResultSet rs, String column) throws SQLException {
    OffsetDateTime value = rs.getObject(column, OffsetDateTime.class);
    return value == null ? null : value.toInstant();
  }
}

package com.shreyasks.employeemanagement.employee;

import com.shreyasks.employeemanagement.configuration.BusinessTime;
import com.shreyasks.employeemanagement.exception.ApiException;
import com.shreyasks.employeemanagement.exception.ApiErrorCode;
import com.shreyasks.employeemanagement.exception.DomainErrors;
import com.shreyasks.employeemanagement.location.BaseLocation;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

@Repository
@Slf4j
public class EmployeeRepository {

  /** The last column is the base location that applies on the organization's current date. */
  private static final String COLUMNS_IN_ZONE =
      "id, identity_user_id, employee_code, first_name, last_name, email, "
          + "COALESCE(phone, ''), department, title, manager_id, employment_type, status, "
          + "hire_date, COALESCE(skill_tags, '[]'::jsonb), "
          + "COALESCE(emergency_contact_name, ''), "
          + "COALESCE(emergency_contact_phone, ''), "
          + "COALESCE(emergency_contact_relationship, ''), created_at, updated_at, "
          + "(SELECT json_build_object('locationId', l.id, 'countryCode', l.country_code, "
          + "'name', l.name, 'effectiveFrom', b.effective_from)::text "
          + "FROM employee_base_locations b JOIN locations l ON l.id = b.location_id "
          + "WHERE b.employee_id = employees.id "
          + "AND b.effective_from <= (now() AT TIME ZONE '%s')::date "
          + "ORDER BY b.effective_from DESC LIMIT 1)";

  private final NamedParameterJdbcTemplate jdbc;

  private final ObjectMapper objectMapper;

  private final String columns;

  public EmployeeRepository(
      NamedParameterJdbcTemplate jdbc, ObjectMapper objectMapper, BusinessTime businessTime) {
    this.jdbc = jdbc;
    this.objectMapper = objectMapper;
    // A ZoneId never holds a quote.
    this.columns = COLUMNS_IN_ZONE.formatted(businessTime.zone().getId());
  }

  public boolean exists(UUID id) {
    return Boolean.TRUE.equals(
        jdbc.queryForObject(
            "SELECT EXISTS (SELECT 1 FROM employees WHERE id = :id)",
            Map.of("id", id),
            Boolean.class));
  }

  public boolean isEligibleApprover(UUID id) {
    return Boolean.TRUE.equals(
        jdbc.queryForObject(
            "SELECT EXISTS (SELECT 1 FROM employees WHERE id=:id "
                + "AND identity_user_id IS NOT NULL AND status='active')",
            Map.of("id", id),
            Boolean.class));
  }

  /** Finds the nearest manager above the employee, skipping the employee who submitted it. */
  public UUID nearestManager(UUID employeeId, UUID submitterEmployeeId) {
    return jdbc
        .query(
            "WITH RECURSIVE manager_chain(id, manager_id, depth, path) AS ("
                + "SELECT manager.id, manager.manager_id, 1, ARRAY[employee.id, manager.id] "
                + "FROM employees employee JOIN employees manager ON manager.id=employee.manager_id "
                + "WHERE employee.id=:employeeId "
                + "UNION ALL "
                + "SELECT next_manager.id, next_manager.manager_id, chain.depth+1, "
                + "chain.path || next_manager.id FROM manager_chain chain "
                + "JOIN employees next_manager ON next_manager.id=chain.manager_id "
                + "WHERE chain.manager_id IS NOT NULL AND NOT next_manager.id=ANY(chain.path)) "
                + "SELECT chain.id FROM manager_chain chain JOIN employees approver ON approver.id=chain.id "
                + "WHERE chain.id<>:submitterEmployeeId AND approver.identity_user_id IS NOT NULL "
                + "AND approver.status='active' ORDER BY chain.depth LIMIT 1",
            Map.of("employeeId", employeeId, "submitterEmployeeId", submitterEmployeeId),
            (rs, row) -> rs.getObject("id", UUID.class))
        .stream()
        .findFirst()
        .orElse(null);
  }

  public boolean inManagementTree(UUID root, UUID employee) {
    return Boolean.TRUE.equals(
        jdbc.queryForObject(
            "WITH RECURSIVE team(id) AS ("
                + "SELECT id FROM employees WHERE id = :root "
                + "UNION SELECT e.id FROM employees e JOIN team t ON e.manager_id = t.id) "
                + "SELECT EXISTS (SELECT 1 FROM team WHERE id = :employee)",
            Map.of("root", root, "employee", employee),
            Boolean.class));
  }

  public boolean isInSubtree(UUID root, UUID employee) {
    if (root.equals(employee)) return true;
    return Boolean.TRUE.equals(
        jdbc.queryForObject(
            "WITH RECURSIVE team(id) AS ("
                + "SELECT id FROM employees WHERE manager_id = :root "
                + "UNION SELECT e.id FROM employees e JOIN team t ON e.manager_id = t.id) "
                + "SELECT EXISTS (SELECT 1 FROM team WHERE id = :employee)",
            Map.of("root", root, "employee", employee),
            Boolean.class));
  }

  public Employee find(UUID id) {
    return jdbc
        .query("SELECT " + columns + " FROM employees WHERE id = :id", Map.of("id", id), mapper())
        .stream()
        .findFirst()
        .orElseThrow(DomainErrors::employeeNotFound);
  }

  public EmployeePageData list(String q, String department, String status, int limit, int offset) {
    return list("", Map.of(), q, department, status, limit, offset);
  }

  public EmployeePageData listManaged(
      UUID root, String q, String department, String status, int limit, int offset) {
    String scope =
        " WHERE id IN (WITH RECURSIVE team(id) AS ("
            + "SELECT id FROM employees WHERE id = :managerId "
            + "UNION SELECT e.id FROM employees e JOIN team t ON e.manager_id = t.id) SELECT id FROM team)";
    return list(scope, Map.of("managerId", root), q, department, status, limit, offset);
  }

  private EmployeePageData list(
      String scope,
      Map<String, Object> scopeParams,
      String q,
      String department,
      String status,
      int limit,
      int offset) {
    String filter =
        scope
            + (scope.isBlank() ? " WHERE " : " AND ")
            + "(:department = '' OR department = :department) "
            + "AND (:status = '' OR status = :status) "
            + "AND (:q = '' OR employee_code ILIKE '%' || :q || '%' "
            + "OR first_name ILIKE '%' || :q || '%' "
            + "OR last_name ILIKE '%' || :q || '%' "
            + "OR email ILIKE '%' || :q || '%' "
            + "OR phone ILIKE '%' || :q || '%' "
            + "OR department ILIKE '%' || :q || '%' "
            + "OR title ILIKE '%' || :q || '%' "
            + "OR skill_tags::text ILIKE '%' || :q || '%')";
    Map<String, Object> params = new HashMap<>(scopeParams);
    params.putAll(
        Map.of(
            "q", q,
            "department", department,
            "status", status,
            "limit", limit,
            "offset", offset));
    List<Employee> employees =
        jdbc.query(
            "SELECT "
                + columns
                + " FROM employees"
                + filter
                + " ORDER BY last_name, first_name LIMIT :limit OFFSET :offset",
            params,
            mapper());
    Long total = jdbc.queryForObject("SELECT COUNT(*) FROM employees" + filter, params, Long.class);
    return new EmployeePageData(employees, total == null ? 0 : total);
  }

  public Employee create(Employee employee) {
    MapSqlParameterSource params =
        employeeParams(employee).addValue("managerId", employee.getManagerId(), Types.OTHER);
    try {
      return jdbc.queryForObject(
          "INSERT INTO employees (employee_code, first_name, last_name, email, phone, "
              + "department, title, manager_id, employment_type, status, hire_date, skill_tags, "
              + "emergency_contact_name, emergency_contact_phone, emergency_contact_relationship) "
              + "VALUES (:employeeCode, :firstName, :lastName, :email, NULLIF(:phone, ''), "
              + ":department, :title, :managerId, :employmentType, :status, :hireDate, "
              + "CAST(:skillTags AS jsonb), NULLIF(:emergencyName, ''), "
              + "NULLIF(:emergencyPhone, ''), NULLIF(:emergencyRelationship, '')) RETURNING "
              + columns,
          params,
          mapper());
    } catch (DataIntegrityViolationException error) {
      log.warn("employee_create_conflict");
      throw DomainErrors.employeeConflict();
    }
  }

  public Employee update(UUID id, Employee employee) {
    return update(id, employee, null);
  }

  public Employee updateAdmin(UUID id, Employee employee, Instant expectedUpdatedAt) {
    return update(id, employee, expectedUpdatedAt);
  }

  private Employee update(UUID id, Employee employee, Instant expectedUpdatedAt) {
    MapSqlParameterSource params =
        employeeParams(employee)
            .addValue("id", id)
            .addValue("managerId", employee.getManagerId(), Types.OTHER);
    String expectedUpdatedAtClause = "";
    if (expectedUpdatedAt != null) {
      expectedUpdatedAtClause = " AND updated_at=:expectedUpdatedAt";
      params.addValue(
          "expectedUpdatedAt",
          OffsetDateTime.ofInstant(expectedUpdatedAt, java.time.ZoneOffset.UTC),
          Types.TIMESTAMP_WITH_TIMEZONE);
    }
    try {
      List<Employee> updated =
          jdbc.query(
              "UPDATE employees SET employee_code=:employeeCode, first_name=:firstName, "
                  + "last_name=:lastName, email=:email, phone=NULLIF(:phone, ''), "
                  + "department=:department, title=:title, manager_id=:managerId, "
                  + "employment_type=:employmentType, status=:status, hire_date=:hireDate, "
                  + "skill_tags=CAST(:skillTags AS jsonb), "
                  + "emergency_contact_name=NULLIF(:emergencyName, ''), "
                  + "emergency_contact_phone=NULLIF(:emergencyPhone, ''), "
                  + "emergency_contact_relationship=NULLIF(:emergencyRelationship, ''), "
                  + "updated_at=now() WHERE id=:id"
                  + expectedUpdatedAtClause
                  + " RETURNING "
                  + columns,
              params,
              mapper());
      if (!updated.isEmpty()) return updated.getFirst();
      if (expectedUpdatedAt != null && exists(id)) throw DomainErrors.staleEmployeeRecord();
      throw DomainErrors.employeeNotFound();
    } catch (DataIntegrityViolationException error) {
      log.warn("employee_update_conflict employeeId={}", id);
      throw DomainErrors.employeeConflict();
    }
  }

  public EmployeeAdminAuditEntry appendAdminAudit(
      UUID employeeId,
      String actorSubject,
      String action,
      String reason,
      List<String> changedFields,
      String requestId) {
    try {
      String serializedFields = objectMapper.writeValueAsString(changedFields);
      return jdbc.queryForObject(
          "INSERT INTO employee_admin_audit "
              + "(employee_id, actor_subject, action, reason, changed_fields, request_id) "
              + "VALUES (:employeeId, :actorSubject, :action, :reason, "
              + "CAST(:changedFields AS jsonb), :requestId) "
              + "RETURNING id, employee_id, actor_subject, action, reason, "
              + "changed_fields::text AS changed_fields, request_id, created_at",
          new MapSqlParameterSource()
              .addValue("employeeId", employeeId)
              .addValue("actorSubject", actorSubject)
              .addValue("action", action)
              .addValue("reason", reason)
              .addValue("changedFields", serializedFields)
              .addValue("requestId", requestId),
          adminAuditMapper());
    } catch (JacksonException error) {
      throw new IllegalStateException("Unable to encode employee admin audit fields", error);
    }
  }

  public List<EmployeeAdminAuditEntry> listAdminAudit(UUID employeeId, int limit, int offset) {
    return jdbc.query(
        "SELECT id, employee_id, actor_subject, action, reason, "
            + "changed_fields::text AS changed_fields, request_id, created_at "
            + "FROM employee_admin_audit WHERE employee_id=:employeeId "
            + "ORDER BY created_at DESC, id DESC LIMIT :limit OFFSET :offset",
        Map.of("employeeId", employeeId, "limit", limit, "offset", offset),
        adminAuditMapper());
  }

  public long countAdminAudit(UUID employeeId) {
    Long count =
        jdbc.queryForObject(
            "SELECT COUNT(*) FROM employee_admin_audit WHERE employee_id=:employeeId",
            Map.of("employeeId", employeeId),
            Long.class);
    return count == null ? 0 : count;
  }

  public Employee linkIdentity(UUID id, String identityUserId) {
    try {
      return jdbc
          .query(
              "UPDATE employees SET identity_user_id=:identityUserId, updated_at=now() "
                  + "WHERE id=:id RETURNING "
                  + columns,
              new MapSqlParameterSource()
                  .addValue("id", id)
                  .addValue("identityUserId", identityUserId, Types.VARCHAR),
              mapper())
          .stream()
          .findFirst()
        .orElseThrow(DomainErrors::employeeNotFound);
    } catch (DataIntegrityViolationException error) {
      log.warn("employee_identity_link_conflict employeeId={}", id);
      throw new ApiException(ApiErrorCode.IDENTITY_CONFLICT);
    }
  }

  public void delete(UUID id) {
    if (!exists(id)) {
      throw DomainErrors.employeeNotFound();
    }
    if (Boolean.TRUE.equals(
        jdbc.queryForObject(
            "SELECT identity_user_id IS NOT NULL FROM employees WHERE id=:id",
            Map.of("id", id),
            Boolean.class))) {
      throw new ApiException(ApiErrorCode.IDENTITY_LINKED);
    }
    if (Boolean.TRUE.equals(
        jdbc.queryForObject(
            "SELECT EXISTS (SELECT 1 FROM employees WHERE manager_id=:id)",
            Map.of("id", id),
            Boolean.class))) {
      throw new ApiException(ApiErrorCode.EMPLOYEE_HAS_REPORTS);
    }
    if (Boolean.TRUE.equals(
        jdbc.queryForObject(
            "SELECT EXISTS (SELECT 1 FROM time_entries WHERE employee_id=:id) "
                + "OR EXISTS (SELECT 1 FROM employee_monthly_time_entries WHERE employee_id=:id) "
                + "OR EXISTS (SELECT 1 FROM employee_work_entries WHERE employee_id=:id) "
                + "OR EXISTS (SELECT 1 FROM employee_attendance WHERE employee_id=:id) "
                + "OR EXISTS (SELECT 1 FROM employee_leaves WHERE employee_id=:id) "
                + "OR EXISTS (SELECT 1 FROM expenses WHERE employee_id=:id) "
                + "OR EXISTS (SELECT 1 FROM employee_feedback_requests "
                + "WHERE employee_id=:id OR manager_id=:id OR reviewer_employee_id=:id)",
            Map.of("id", id),
            Boolean.class))) {
      throw new ApiException(ApiErrorCode.TIME_ENTRIES_LINKED);
    }
    jdbc.update("DELETE FROM employees WHERE id=:id", Map.of("id", id));
  }

  private MapSqlParameterSource employeeParams(Employee employee) {
    try {
      return new MapSqlParameterSource()
          .addValue("employeeCode", employee.getEmployeeCode())
          .addValue("firstName", employee.getFirstName())
          .addValue("lastName", employee.getLastName())
          .addValue("email", employee.getEmail())
          .addValue("phone", employee.getPhone() == null ? "" : employee.getPhone())
          .addValue("department", employee.getDepartment())
          .addValue("title", employee.getTitle())
          .addValue("employmentType", employee.getEmploymentType())
          .addValue("status", employee.getStatus())
          .addValue("hireDate", employee.getHireDate())
          .addValue(
              "skillTags",
              objectMapper.writeValueAsString(
                  employee.getSkillTags() == null ? List.of() : employee.getSkillTags()))
          .addValue(
              "emergencyName",
              employee.getEmergencyContact() == null
                  ? ""
                  : employee.getEmergencyContact().getName())
          .addValue(
              "emergencyPhone",
              employee.getEmergencyContact() == null
                  ? ""
                  : employee.getEmergencyContact().getPhone())
          .addValue(
              "emergencyRelationship",
              employee.getEmergencyContact() == null
                  ? ""
                  : employee.getEmergencyContact().getRelationship());
    } catch (JacksonException error) {
      throw new IllegalArgumentException("Unable to encode skill tags", error);
    }
  }

  private RowMapper<Employee> mapper() {
    return (result, row) -> map(result);
  }

  private RowMapper<EmployeeAdminAuditEntry> adminAuditMapper() {
    return (result, row) -> {
      List<String> changedFields;
      try {
        changedFields =
            objectMapper.readValue(
                result.getString("changed_fields"),
                objectMapper
                    .getTypeFactory()
                    .constructCollectionType(ArrayList.class, String.class));
      } catch (JacksonException error) {
        throw new SQLException("Invalid employee admin audit changed_fields JSON", error);
      }
      return new EmployeeAdminAuditEntry(
          result.getObject("id", UUID.class),
          result.getObject("employee_id", UUID.class),
          result.getString("actor_subject"),
          result.getString("action"),
          result.getString("reason"),
          changedFields,
          result.getString("request_id"),
          result.getTimestamp("created_at").toInstant());
    };
  }

  private Employee map(ResultSet result) throws SQLException {
    List<String> tags;
    try {
      tags =
          objectMapper.readValue(
              result.getString(14),
              objectMapper.getTypeFactory().constructCollectionType(ArrayList.class, String.class));
    } catch (JacksonException error) {
      throw new SQLException("Invalid skill_tags JSON", error);
    }
    if (tags.isEmpty()) {
      tags = null;
    }
    EmergencyContact contact = null;
    String contactName = result.getString(15);
    String contactPhone = result.getString(16);
    String contactRelationship = result.getString(17);
    if (!contactName.isBlank() || !contactPhone.isBlank() || !contactRelationship.isBlank()) {
      contact = new EmergencyContact(contactName, contactPhone, contactRelationship);
    }
    return new Employee(
        result.getObject(1, UUID.class),
        result.getString(2),
        result.getString(3),
        result.getString(4),
        result.getString(5),
        result.getString(6),
        result.getString(7),
        result.getString(8),
        result.getString(9),
        result.getObject(10, UUID.class),
        result.getString(11),
        result.getString(12),
        result.getObject(13, java.time.LocalDate.class),
        tags,
        contact,
        result.getTimestamp(18).toInstant(),
        result.getTimestamp(19).toInstant(),
        baseLocation(result.getString(20)));
  }

  private BaseLocation baseLocation(String value) throws SQLException {
    if (value == null) return null;
    try {
      return objectMapper.readValue(value, BaseLocation.class);
    } catch (JacksonException error) {
      throw new SQLException("Invalid base location JSON", error);
    }
  }

  public record EmployeePageData(List<Employee> employees, long total) {}
}

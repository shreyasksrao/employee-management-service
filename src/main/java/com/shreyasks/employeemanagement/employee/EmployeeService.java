package com.shreyasks.employeemanagement.employee;

import com.shreyasks.employeemanagement.configuration.PlatformConfiguration;
import com.shreyasks.employeemanagement.exception.DomainErrors;
import com.shreyasks.employeemanagement.exception.ApiErrorCode;
import com.shreyasks.employeemanagement.exception.ApiException;
import com.shreyasks.employeemanagement.http.PageResponse;
import com.shreyasks.employeemanagement.location.BaseLocationRepository;
import com.shreyasks.employeemanagement.location.LocationRepository;
import java.util.ArrayList;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Slf4j
public class EmployeeService {

  private static final Pattern SAFE_REQUEST_ID = Pattern.compile("[A-Za-z0-9][A-Za-z0-9._-]{0,63}");

  private static final String BASE_LOCATION_FIELD = "baseLocation";

  private final EmployeeRepository repository;

  private final PlatformConfiguration configuration;

  private final LocationRepository locations;

  private final BaseLocationRepository baseLocations;

  public EmployeePage list(String query, String department, String status, int limit, int offset) {
    return list(null, query, department, status, limit, offset);
  }

  public EmployeePage listManaged(
      UUID managerId, String query, String department, String status, int limit, int offset) {
    return list(managerId, query, department, status, limit, offset);
  }

  private EmployeePage list(
      UUID managerId, String query, String department, String status, int limit, int offset) {
    int effectiveLimit =
        limit <= 0 || limit > configuration.getPagination().getMaxPageSize()
            ? configuration.getPagination().getDefaultPageSize()
            : limit;
    String q = query == null ? "" : query.trim();
    String normalizedDepartment = department == null ? "" : department.trim();
    String normalizedStatus = status == null ? "" : status.trim();
    EmployeeRepository.EmployeePageData data =
        managerId == null
            ? repository.list(q, normalizedDepartment, normalizedStatus, effectiveLimit, offset)
            : repository.listManaged(
                managerId, q, normalizedDepartment, normalizedStatus, effectiveLimit, offset);
    log.debug(
        "employee_list_completed managerId={} returned={} total={} limit={} offset={}",
        managerId,
        data.employees().size(),
        data.total(),
        effectiveLimit,
        offset);
    return new EmployeePage(
        data.employees(), new PageResponse.Pagination(data.total(), effectiveLimit, offset));
  }

  public Employee get(UUID id) {
    Employee employee = repository.find(id);
    log.debug("employee_read employeeId={}", id);
    return employee;
  }

  public Employee create(EmployeeRequest request) {
    Employee employee = normalize(request);
    Employee created = repository.create(employee);
    log.info("employee_created employeeId={} managerId={}", created.getId(), created.getManagerId());
    return created;
  }

  public Employee createManaged(UUID managerId, EmployeeRequest request) {
    UUID parentId = request.managerId() == null ? managerId : request.managerId();
    ensureManagerAssignment(managerId, parentId, null);
    return create(request.withManagerId(parentId));
  }

  public Employee update(UUID id, EmployeeRequest request) {
    Employee employee = normalize(request);
    Employee updated = repository.update(id, employee);
    log.info("employee_updated employeeId={}", id);
    return updated;
  }

  public Employee updateManaged(UUID managerId, UUID id, EmployeeRequest request) {
    UUID parentId = request.managerId() == null ? managerId : request.managerId();
    ensureManagerAssignment(managerId, parentId, id);
    return update(id, request.withManagerId(parentId));
  }

  /**
   * Creates an employee anywhere in the organization, including the first record of a new
   * installation, which no manager-scoped route can create. The audit entry lists the populated
   * field names only.
   */
  @Transactional
  public EmployeeAdminCorrectionResponse createAsAdmin(
      EmployeeAdminCreateRequest creation, String actorSubject, String requestId) {
    requireActor(actorSubject);
    String reason = requireReason(creation.getReason());
    UUID locationId = creation.getBaseLocationId();
    if (locationId != null && !locations.exists(locationId)) {
      throw DomainErrors.validation("baseLocationId does not name a location.");
    }
    Employee created = repository.create(normalize(creation.getEmployee()));
    var populatedFields = new ArrayList<>(changedFields(new Employee(), created));
    if (locationId != null) {
      baseLocations.add(created.getId(), locationId, created.getHireDate());
      created = repository.find(created.getId());
      populatedFields.add(BASE_LOCATION_FIELD);
    }
    String safeRequestId = safeRequestId(requestId);
    EmployeeAdminAuditEntry audit =
        repository.appendAdminAudit(
            created.getId(),
            actorSubject,
            "employee.created",
            reason,
            populatedFields,
            safeRequestId);
    log.info(
        "employee_admin_created employeeId={} managerId={} requestId={}",
        created.getId(),
        created.getManagerId(),
        safeRequestId == null ? "none" : safeRequestId);
    return new EmployeeAdminCorrectionResponse(created, audit);
  }

  @Transactional
  public EmployeeAdminCorrectionResponse correctAsAdmin(
      UUID employeeId,
      EmployeeAdminCorrectionRequest correction,
      String actorSubject,
      String requestId) {
    requireActor(actorSubject);
    String reason = requireReason(correction.getReason());

    Employee current = repository.find(employeeId);
    if (!Objects.equals(current.getUpdatedAt(), correction.getExpectedUpdatedAt())) {
      throw DomainErrors.staleEmployeeRecord();
    }

    Employee replacement = normalize(correction.getEmployee());
    UUID managerId = replacement.getManagerId();
    if (managerId != null
        && (employeeId.equals(managerId) || repository.isInSubtree(employeeId, managerId))) {
      throw DomainErrors.invalidManagerHierarchy();
    }

    var changedFields = changedFields(current, replacement);
    Employee updated =
        changedFields.isEmpty()
            ? current
            : repository.updateAdmin(employeeId, replacement, correction.getExpectedUpdatedAt());
    String safeRequestId = safeRequestId(requestId);
    EmployeeAdminAuditEntry audit =
        repository.appendAdminAudit(
            employeeId, actorSubject, "employee.corrected", reason, changedFields, safeRequestId);
    log.info(
        "employee_admin_correction employeeId={} changedFields={} requestId={}",
        employeeId,
        changedFields,
        safeRequestId == null ? "none" : safeRequestId);
    return new EmployeeAdminCorrectionResponse(updated, audit);
  }

  /** Records who changed an employee's base location and why; call it in the changing transaction. */
  public void auditBaseLocationChange(
      UUID employeeId, String reason, String actorSubject, String requestId) {
    requireActor(actorSubject);
    repository.appendAdminAudit(
        employeeId,
        actorSubject,
        "employee.base_location_changed",
        requireReason(reason),
        java.util.List.of(BASE_LOCATION_FIELD),
        safeRequestId(requestId));
  }

  public PageResponse<EmployeeAdminAuditEntry> adminAudit(UUID employeeId, int limit, int offset) {
    if (limit < 1 || offset < 0) {
      throw DomainErrors.invalidQuery("limit must be positive and offset must be non-negative.");
    }
    var entries = repository.listAdminAudit(employeeId, limit, offset);
    long total = repository.countAdminAudit(employeeId);
    log.debug(
        "employee_admin_audit_read employeeId={} returned={} total={} limit={} offset={}",
        employeeId,
        entries.size(),
        total,
        limit,
        offset);
    return new PageResponse<>(entries, new PageResponse.Pagination(total, limit, offset));
  }

  private void requireActor(String actorSubject) {
    if (actorSubject == null || actorSubject.isBlank()) {
      throw new ApiException(
          ApiErrorCode.UNAUTHORIZED, "An authenticated administrator is required.");
    }
  }

  private String requireReason(String value) {
    String reason = value == null ? "" : value.strip();
    if (reason.length() < 10) {
      throw DomainErrors.validation("reason must contain at least 10 non-whitespace characters.");
    }
    return reason;
  }

  private String safeRequestId(String requestId) {
    return requestId != null && SAFE_REQUEST_ID.matcher(requestId).matches() ? requestId : null;
  }

  private void ensureManagerAssignment(UUID managerId, UUID parentId, UUID employeeId) {
    if (!repository.inManagementTree(managerId, parentId)
        || (employeeId != null && repository.isInSubtree(employeeId, parentId))) {
      throw DomainErrors.invalidReference();
    }
  }

  public Employee linkIdentity(UUID id, String identityUserId) {
    if (identityUserId == null || identityUserId.isBlank()) {
      throw new IllegalArgumentException("identityUserId is required.");
    }
    Employee linked = repository.linkIdentity(id, identityUserId.trim());
    log.info("employee_identity_linked employeeId={}", id);
    return linked;
  }

  public Employee unlinkIdentity(UUID id) {
    Employee unlinked = repository.linkIdentity(id, null);
    log.info("employee_identity_unlinked employeeId={}", id);
    return unlinked;
  }

  public void delete(UUID id) {
    repository.delete(id);
    log.info("employee_deleted employeeId={}", id);
  }

  private Employee normalize(EmployeeRequest request) {
    PlatformConfiguration.Employee employeeConfiguration = configuration.getEmployee();
    Employee employee =
        request.normalized(
            employeeConfiguration.getDefaultEmploymentType(),
            employeeConfiguration.getDefaultStatus(),
            employeeConfiguration.getEmploymentTypes().stream()
                .map(PlatformConfiguration.Option::getValue)
                .filter(value -> value != null && !value.isBlank())
                .map(value -> value.toLowerCase(Locale.ROOT))
                .collect(Collectors.toSet()),
            employeeConfiguration.getStatuses().stream()
                .map(PlatformConfiguration.Option::getValue)
                .filter(value -> value != null && !value.isBlank())
                .map(value -> value.toLowerCase(Locale.ROOT))
                .collect(Collectors.toSet()));
    if (employee.getManagerId() != null && !repository.exists(employee.getManagerId())) {
      throw DomainErrors.invalidReference();
    }
    if (employee.getSkillTags() != null
        && employee.getSkillTags().stream().anyMatch(tag -> tag.length() > 64)) {
      throw DomainErrors.validation("Each skillTag must be at most 64 characters.");
    }
    return employee;
  }

  private java.util.List<String> changedFields(Employee current, Employee replacement) {
    var changed = new ArrayList<String>();
    addIfChanged(changed, "employeeCode", current.getEmployeeCode(), replacement.getEmployeeCode());
    addIfChanged(changed, "firstName", current.getFirstName(), replacement.getFirstName());
    addIfChanged(changed, "lastName", current.getLastName(), replacement.getLastName());
    addIfChanged(changed, "email", current.getEmail(), replacement.getEmail());
    addIfChanged(changed, "phone", blankToNull(current.getPhone()), replacement.getPhone());
    addIfChanged(changed, "department", current.getDepartment(), replacement.getDepartment());
    addIfChanged(changed, "title", current.getTitle(), replacement.getTitle());
    addIfChanged(changed, "managerId", current.getManagerId(), replacement.getManagerId());
    addIfChanged(
        changed, "employmentType", current.getEmploymentType(), replacement.getEmploymentType());
    addIfChanged(changed, "status", current.getStatus(), replacement.getStatus());
    addIfChanged(changed, "hireDate", current.getHireDate(), replacement.getHireDate());
    addIfChanged(
        changed,
        "skillTags",
        current.getSkillTags() == null ? java.util.List.of() : current.getSkillTags(),
        replacement.getSkillTags() == null ? java.util.List.of() : replacement.getSkillTags());
    addIfChanged(
        changed,
        "emergencyContact",
        current.getEmergencyContact(),
        replacement.getEmergencyContact());
    return java.util.List.copyOf(changed);
  }

  private void addIfChanged(
      java.util.List<String> fields, String field, Object current, Object next) {
    if (!Objects.equals(current, next)) fields.add(field);
  }

  private String blankToNull(String value) {
    return value == null || value.isBlank() ? null : value;
  }
}

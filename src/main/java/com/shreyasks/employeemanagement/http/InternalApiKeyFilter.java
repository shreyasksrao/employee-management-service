package com.shreyasks.employeemanagement.http;

import com.shreyasks.employeemanagement.attendance.MonthlyAttendanceController;
import com.shreyasks.employeemanagement.exception.ApiErrorCode;
import com.shreyasks.employeemanagement.exception.ApiErrorResponse;
import com.shreyasks.employeemanagement.holiday.HolidayController;
import com.shreyasks.employeemanagement.location.LocationController;
import com.shreyasks.employeemanagement.integration.outbox.NotificationOutboxConstants;
import com.shreyasks.employeemanagement.worktag.WorkTagController;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import tools.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Autowired;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
@Slf4j
public class InternalApiKeyFilter extends OncePerRequestFilter {
  public static final String MANAGER_ATTRIBUTE = EmployeeAccess.class.getName() + ".manager";
  public static final String ADMIN_ATTRIBUTE = EmployeeAccess.class.getName() + ".admin";

  private static final String ADMIN_EMPLOYEES_PATH = "/api/v1/admin/employees";

  private final String expected;
  private final EmployeeAccess access;
  private final ObjectMapper objectMapper;
  private final ManagementPort managementPort;

  @Autowired
  public InternalApiKeyFilter(
      @Value("${EMPLOYEE_INTERNAL_API_TOKEN:}") String expected,
      EmployeeAccess access,
      ObjectMapper objectMapper,
      ManagementPort managementPort) {
    this.expected = expected;
    this.access = access;
    this.objectMapper = objectMapper;
    this.managementPort = managementPort;
  }

  public InternalApiKeyFilter(String expected, EmployeeAccess access, ObjectMapper objectMapper) {
    this(expected, access, objectMapper, new ManagementPort());
  }

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws ServletException, IOException {
    // The management port (health, Prometheus) is published on loopback only and carries no
    // employee data; the probe paths on the API port expose only UP/DOWN.
    if (managementPort.isManagementRequest(request.getLocalPort())
        || "/healthz".equals(request.getRequestURI())
        || "/livez".equals(request.getRequestURI())
        || "/readyz".equals(request.getRequestURI())
        || request.getRequestURI().equals("/actuator/health")
        || request.getRequestURI().startsWith("/actuator/health/")) {
      chain.doFilter(request, response);
      return;
    }
    byte[] provided =
        request.getHeader("X-Internal-API-Key") == null
            ? new byte[0]
            : request.getHeader("X-Internal-API-Key").getBytes(StandardCharsets.UTF_8);
    if (expected.isBlank()
        || !MessageDigest.isEqual(provided, expected.getBytes(StandardCharsets.UTF_8))) {
      reject(response, ApiErrorCode.UNAUTHORIZED, "Authentication through the BFF is required.");
      return;
    }
    String subject = request.getHeader("X-Authenticated-Subject");
    if (subject == null || subject.isBlank()) {
      reject(response, ApiErrorCode.UNAUTHORIZED, "An authenticated identity is required.");
      return;
    }
    UUID employee = access.employeeFor(subject);
    boolean admin = hasRole(request.getHeader("X-Authenticated-Roles"), "platform_admin");
    String requestPath = request.getRequestURI();
    String requestMethod = request.getMethod();
    // Identity linking is reserved for platform administration and does not require the
    // administrator to have an employee record of their own.
    if (isEmployeeIdentityMutation(requestPath, requestMethod)) {
      if (!admin) {
        reject(response, ApiErrorCode.FORBIDDEN, ApiErrorCode.FORBIDDEN.description());
        return;
      }
      request.setAttribute(EmployeeAccess.EMPLOYEE_ATTRIBUTE, employee);
      request.setAttribute(EmployeeAccess.SUBJECT_ATTRIBUTE, subject);
      request.setAttribute(ADMIN_ATTRIBUTE, true);
      response.setHeader("Cache-Control", "no-store");
      chain.doFilter(request, response);
      return;
    }
    if (admin && isAllowedAdminRequest(request.getRequestURI(), request.getMethod())) {
      request.setAttribute(EmployeeAccess.EMPLOYEE_ATTRIBUTE, employee);
      request.setAttribute(EmployeeAccess.SUBJECT_ATTRIBUTE, subject);
      request.setAttribute(ADMIN_ATTRIBUTE, true);
      response.setHeader("Cache-Control", "no-store");
      chain.doFilter(request, response);
      return;
    }
    if (employee == null) {
      reject(
          response,
          ApiErrorCode.EMPLOYEE_NOT_LINKED,
          "Your account is not linked to an employee. Contact your administrator.");
      return;
    }
    request.setAttribute(EmployeeAccess.EMPLOYEE_ATTRIBUTE, employee);
    request.setAttribute(EmployeeAccess.SUBJECT_ATTRIBUTE, subject);
    request.setAttribute(ADMIN_ATTRIBUTE, admin);
    boolean manager =
        java.util.Arrays.stream(
                request.getHeader("X-Authenticated-Roles") == null
                    ? new String[0]
                    : request.getHeader("X-Authenticated-Roles").split(","))
            .anyMatch(role -> "manager".equalsIgnoreCase(role.trim()));
    request.setAttribute(MANAGER_ATTRIBUTE, manager);
    response.setHeader("Cache-Control", "no-store");
    String path = request.getRequestURI();
    String method = request.getMethod();
    boolean read = method.equals("GET");
    boolean write = method.equals("PUT") || method.equals("DELETE");
    boolean allowed =
        read
            && (path.equals("/api/v1/configuration")
                || path.equals("/api/v1/work-tags")
                || path.equals("/api/v1/holidays")
                || path.equals("/api/v1/attendance")
                || path.equals(MonthlyAttendanceController.MONTH_PATH)
                || (manager && path.equals(MonthlyAttendanceController.TEAM_PATH))
                || path.equals("/api/v1/employees")
                || path.equals("/api/v1/employees/me")
                || path.equals("/api/v1/employees/" + employee)
                || (manager && isEmployeePath(path) && access.manages(employee, employeeId(path))));
    if (path.equals("/api/v1/approvals") && manager && read) allowed = true;
    if (path.equals("/api/v1/feedback/received") && read) allowed = true;
    if (path.equals("/api/v1/feedback/given") && manager && read) allowed = true;
    if (path.equals("/api/v1/feedback/assigned") && read) allowed = true;
    if (manager && method.equals("POST") && isEmployeeFeedbackRequestPath(path)) {
      allowed |= access.manages(employee, feedbackEmployeeId(path));
    }
    if (method.equals("POST") && isFeedbackResponsePath(path)) {
      allowed |= access.hasFeedbackRequest(employee, feedbackRequestId(path));
    }
    if (manager && "POST".equals(method) && path.startsWith("/api/v1/approvals/")) {
      String[] parts = path.substring("/api/v1/approvals/".length()).split("/");
      if (parts.length == 2 && isUuid(parts[1])) {
        String resource = switch (parts[0]) {
          case "leaves" -> "leaves";
          case "expenses" -> "expenses";
          default -> "";
        };
        if (!resource.isEmpty()) {
          allowed |= access.isAssignedApprover(employee, resource, UUID.fromString(parts[1]));
        }
      }
    }
    if (manager && path.equals("/api/v1/employees") && method.equals("POST")) allowed = true;
    if (manager && isEmployeePath(path) && write) {
      allowed |= access.manages(employee, employeeId(path));
    }
    for (String resource : new String[] {"time-entries", "expenses", "leaves"}) {
      String collection = "/api/v1/employees/" + employee + "/" + resource;
      allowed |= path.equals(collection) && (read || method.equals("POST"));
      if (manager && isEmployeeResourcePath(path, resource)) {
        UUID targetEmployee = employeeResourceId(path);
        allowed |= access.manages(employee, targetEmployee) && (read || method.equals("POST"));
      }
      if (!resource.equals("leaves")) {
        allowed |=
            read
                && (path.equals("/api/v1/" + resource)
                    || path.equals("/api/v1/" + resource + "/summary")
                    || (resource.equals("time-entries")
                        && path.equals("/api/v1/time-entries/monthly-summary")));
      }
      String prefix = "/api/v1/" + resource + "/";
      if (write && path.startsWith(prefix)) {
        try {
          UUID resourceId = UUID.fromString(path.substring(prefix.length()));
          allowed |=
              manager
                  ? access.managesAny(employee, resource, resourceId)
                  : access.owns(employee, resource, resourceId);
        } catch (IllegalArgumentException ignored) {
          // Invalid or nested IDs cannot grant access.
        }
      }
    }
    String[] requestedIds = request.getParameterValues("employeeId");
    if (requestedIds != null) {
      for (String id : requestedIds) {
        try {
          UUID requestedEmployee = UUID.fromString(id);
          allowed &=
              manager
                  ? access.inManagerTree(employee, requestedEmployee)
                  : employee.toString().equals(id);
        } catch (IllegalArgumentException invalidId) {
          allowed = false;
        }
      }
    } else if (manager
        && read
        && (path.equals("/api/v1/expenses")
            || path.equals("/api/v1/expenses/summary")
            || path.equals("/api/v1/time-entries")
            || path.equals("/api/v1/time-entries/summary")
            || path.equals("/api/v1/time-entries/monthly-summary")
            || path.equals("/api/v1/attendance"))) {
      allowed = false;
    }
    if (!allowed) {
      reject(
          response,
          ApiErrorCode.FORBIDDEN,
          "This employee or resource is outside your authorized scope.");
      return;
    }
    // Scope unfiltered collections and aggregates as well as explicitly filtered requests.
    Map<String, String[]> scoped = new LinkedHashMap<>(request.getParameterMap());
    if (!manager || requestedIds == null)
      scoped.put("employeeId", new String[] {employee.toString()});
    chain.doFilter(
        new HttpServletRequestWrapper(request) {
          @Override
          public String getParameter(String name) {
            String[] values = scoped.get(name);
            return values == null || values.length == 0 ? null : values[0];
          }

          @Override
          public String[] getParameterValues(String name) {
            return scoped.get(name);
          }

          @Override
          public Map<String, String[]> getParameterMap() {
            return Collections.unmodifiableMap(scoped);
          }

          @Override
          public java.util.Enumeration<String> getParameterNames() {
            return Collections.enumeration(scoped.keySet());
          }
        },
        response);
  }

  private boolean isEmployeePath(String path) {
    String prefix = "/api/v1/employees/";
    if (!path.startsWith(prefix)) return false;
    String id = path.substring(prefix.length());
    return !id.contains("/") && isUuid(id);
  }

  private boolean isEmployeeIdentityMutation(String path, String method) {
    if (!"PUT".equals(method) && !"DELETE".equals(method)) return false;
    String prefix = "/api/v1/employees/";
    if (!path.startsWith(prefix)) return false;
    String[] parts = path.substring(prefix.length()).split("/");
    return parts.length == 2 && isUuid(parts[0]) && "identity".equals(parts[1]);
  }

  private UUID employeeId(String path) {
    return UUID.fromString(path.substring("/api/v1/employees/".length()));
  }

  private boolean isEmployeeResourcePath(String path, String resource) {
    String prefix = "/api/v1/employees/";
    if (!path.startsWith(prefix)) return false;
    String[] parts = path.substring(prefix.length()).split("/");
    return parts.length == 2 && isUuid(parts[0]) && resource.equals(parts[1]);
  }

  private UUID employeeResourceId(String path) {
    return UUID.fromString(path.substring("/api/v1/employees/".length()).split("/")[0]);
  }

  private boolean isEmployeeFeedbackRequestPath(String path) {
    String prefix = "/api/v1/employees/";
    if (!path.startsWith(prefix)) return false;
    String[] parts = path.substring(prefix.length()).split("/");
    return parts.length == 2 && isUuid(parts[0]) && "feedback-requests".equals(parts[1]);
  }

  private UUID feedbackEmployeeId(String path) {
    return UUID.fromString(path.substring("/api/v1/employees/".length()).split("/")[0]);
  }

  private boolean isFeedbackResponsePath(String path) {
    String prefix = "/api/v1/feedback-requests/";
    if (!path.startsWith(prefix)) return false;
    String[] parts = path.substring(prefix.length()).split("/");
    return parts.length == 2 && isUuid(parts[0]) && "response".equals(parts[1]);
  }

  private UUID feedbackRequestId(String path) {
    return UUID.fromString(path.substring("/api/v1/feedback-requests/".length()).split("/")[0]);
  }

  private boolean isUuid(String value) {
    try {
      UUID.fromString(value);
      return true;
    } catch (IllegalArgumentException invalid) {
      return false;
    }
  }

  private boolean hasRole(String rolesHeader, String expectedRole) {
    if (rolesHeader == null) return false;
    return java.util.Arrays.stream(rolesHeader.split(","))
        .map(String::trim)
        .map(role -> role.startsWith("ROLE_") ? role.substring("ROLE_".length()) : role)
        .anyMatch(role -> expectedRole.equalsIgnoreCase(role));
  }

  private boolean isAllowedAdminRequest(String path, String method) {
    if (path.equals(MonthlyAttendanceController.ADMIN_PATH)) return "GET".equals(method);
    if (path.equals(HolidayController.IMPORT_PATH) || path.equals(WorkTagController.IMPORT_PATH)) {
      return "POST".equals(method);
    }
    for (String list :
        new String[] {
          WorkTagController.ADMIN_PATH, HolidayController.ADMIN_PATH, LocationController.ADMIN_PATH
        }) {
      if (path.equals(list)) return "GET".equals(method) || "POST".equals(method);
      if (path.startsWith(list + "/")) {
        return isUuid(path.substring(list.length() + 1))
            && ("PUT".equals(method) || "DELETE".equals(method));
      }
    }
    if (path.equals(NotificationOutboxConstants.ADMIN_DEAD_LETTERS_PATH)) {
      return "GET".equals(method);
    }
    String outboxPrefix = NotificationOutboxConstants.ADMIN_DEAD_LETTERS_PATH + "/";
    if (path.startsWith(outboxPrefix)) {
      String[] parts = path.substring(outboxPrefix.length()).split("/");
      if (parts.length != 2 || !isUuid(parts[0])) return false;
      return (NotificationOutboxConstants.REPLAY_PATH_SEGMENT.equals(parts[1])
              && "POST".equals(method))
          || (NotificationOutboxConstants.AUDIT_PATH_SEGMENT.equals(parts[1])
              && "GET".equals(method));
    }
    if (path.equals(ADMIN_EMPLOYEES_PATH)) return "GET".equals(method) || "POST".equals(method);
    String prefix = ADMIN_EMPLOYEES_PATH + "/";
    if (!path.startsWith(prefix)) return false;
    String[] parts = path.substring(prefix.length()).split("/");
    if (parts.length == 1 && isUuid(parts[0])) {
      return "GET".equals(method) || "PUT".equals(method);
    }
    if (parts.length == 2
        && isUuid(parts[0])
        && LocationController.BASE_LOCATIONS_SEGMENT.equals(parts[1])) {
      return "GET".equals(method) || "PUT".equals(method);
    }
    return parts.length == 2
        && isUuid(parts[0])
        && "audit".equals(parts[1])
        && "GET".equals(method);
  }

  private void reject(HttpServletResponse response, ApiErrorCode code, String message)
      throws IOException {
    log.warn("request_rejected code={} status={}", code.code(), code.status());
    response.setStatus(code.status());
    response.setContentType("application/json");
    response.setHeader("Cache-Control", "no-store");
    objectMapper.writeValue(response.getWriter(), ApiErrorResponse.of(code, message));
  }
}

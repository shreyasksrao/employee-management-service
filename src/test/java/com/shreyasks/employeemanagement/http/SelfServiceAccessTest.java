package com.shreyasks.employeemanagement.http;

import tools.jackson.databind.ObjectMapper;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class SelfServiceAccessTest {
  @Test
  void actuatorReadinessIsPublicForDeploymentProbes() throws Exception {
    var request = new MockHttpServletRequest("GET", "/actuator/health/readiness");
    var response = new MockHttpServletResponse();
    var called = new java.util.concurrent.atomic.AtomicBoolean();

    new InternalApiKeyFilter("secret", access, new ObjectMapper())
        .doFilter(request, response, (req, res) -> called.set(true));

    assertThat(called.get()).isTrue();
    assertThat(response.getStatus()).isEqualTo(200);
  }

  @Test
  void probePathsOnTheApiPortNeedNoApiKey() throws Exception {
    for (String path : new String[] {"/livez", "/readyz"}) {
      var response = new MockHttpServletResponse();
      var called = new AtomicBoolean();
      new InternalApiKeyFilter("secret", access, new ObjectMapper())
          .doFilter(new MockHttpServletRequest("GET", path), response, (req, res) -> called.set(true));
      assertThat(called).as(path).isTrue();
    }
  }

  @Test
  void prometheusIsServedOnlyOnTheManagementPort() throws Exception {
    var managementPort = new ManagementPort();
    managementPort.bind(9184);
    var filter = new InternalApiKeyFilter(
            new GatewayCallerAuthenticator("secret"), access, new ObjectMapper(), managementPort);

    var onManagementPort = new MockHttpServletRequest("GET", "/actuator/prometheus");
    onManagementPort.setLocalPort(9184);
    var called = new AtomicBoolean();
    filter.doFilter(onManagementPort, new MockHttpServletResponse(), (req, res) -> called.set(true));
    assertThat(called).isTrue();

    // The same path on the API port still needs the internal key and an identity.
    var onApiPort = new MockHttpServletRequest("GET", "/actuator/prometheus");
    onApiPort.setLocalPort(8080);
    var response = new MockHttpServletResponse();
    var calledOnApi = new AtomicBoolean();
    filter.doFilter(onApiPort, response, (req, res) -> calledOnApi.set(true));
    assertThat(calledOnApi).isFalse();
    assertThat(response.getStatus()).isEqualTo(401);

    // Without a bound management server, no port is treated as management.
    var unbound = new MockHttpServletRequest("GET", "/actuator/prometheus");
    unbound.setLocalPort(9184);
    var unboundResponse = new MockHttpServletResponse();
    new InternalApiKeyFilter("secret", access, new ObjectMapper())
        .doFilter(unbound, unboundResponse, (req, res) -> {});
    assertThat(unboundResponse.getStatus()).isEqualTo(401);
  }

  private static final UUID OWN = UUID.fromString("00000000-0000-0000-0000-000000000001");
  private static final UUID OTHER = UUID.fromString("00000000-0000-0000-0000-000000000002");
  private static final UUID APPROVAL = UUID.fromString("00000000-0000-0000-0000-000000000003");
  private static final UUID FEEDBACK_REQUEST =
      UUID.fromString("00000000-0000-0000-0000-000000000004");
  private final EmployeeAccess access =
      new EmployeeAccess(null) {
        @Override
        public UUID employeeFor(String subject) {
          return "UserA".equals(subject) ? OWN : null;
        }

        @Override
        public boolean owns(UUID employee, String resource, UUID id) {
          return OWN.equals(employee) && OWN.equals(id);
        }

        @Override
        public boolean manages(UUID manager, UUID employee) {
          return OWN.equals(manager) && OTHER.equals(employee);
        }

        @Override
        public boolean hasFeedbackRequest(UUID reviewer, UUID requestId) {
          return OWN.equals(reviewer) && FEEDBACK_REQUEST.equals(requestId);
        }

        @Override
        public boolean isAssignedApprover(UUID approver, String resource, UUID id) {
          return OWN.equals(approver) && "leaves".equals(resource) && APPROVAL.equals(id);
        }
      };

  @Test
  void notificationInboxIsNotServedByThisService() throws Exception {
    // The BFF routes the inbox to Notification Service; EMS must not allow-list these paths.
    assertStatus(request("GET", "/api/v1/notifications"), "secret", 403);
    assertStatus(request("PUT", "/api/v1/notifications/read-all"), "secret", 403);
    assertStatus(request("PUT", "/api/v1/notifications/" + OTHER + "/read"), "secret", 403);
    assertStatus(managerRequest("GET", "/api/v1/notifications"), "secret", 403);
  }

  @Test
  void approvalInboxAndDecisionsRequireManagerRoleAndExactAssignment() throws Exception {
    assertStatus(request("GET", "/api/v1/approvals"), "secret", 403);
    assertStatus(managerRequest("GET", "/api/v1/approvals"), "secret", 200);
    assertStatus(managerRequest("POST", "/api/v1/approvals/leaves/" + APPROVAL), "secret", 200);
    assertStatus(managerRequest("POST", "/api/v1/approvals/leaves/" + OTHER), "secret", 403);
    assertStatus(managerRequest("POST", "/api/v1/approvals/expenses/" + APPROVAL), "secret", 403);
  }

  @Test
  void feedbackAccessIsPersonalAndRequestsRequireManagerScopeAndAssignedReviewers()
      throws Exception {
    assertStatus(request("GET", "/api/v1/feedback/received"), "secret", 200);
    assertStatus(request("GET", "/api/v1/feedback/assigned"), "secret", 200);
    assertStatus(request("GET", "/api/v1/feedback/given"), "secret", 403);
    assertStatus(managerRequest("GET", "/api/v1/feedback/given"), "secret", 200);
    assertStatus(
        managerRequest("POST", "/api/v1/employees/" + OTHER + "/feedback-requests"),
        "secret",
        200);
    assertStatus(
        managerRequest("POST", "/api/v1/employees/" + OWN + "/feedback-requests"),
        "secret",
        403);
    assertStatus(
        request("POST", "/api/v1/employees/" + OTHER + "/feedback-requests"), "secret", 403);
    assertStatus(
        request("POST", "/api/v1/feedback-requests/" + FEEDBACK_REQUEST + "/response"),
        "secret",
        200);
    assertStatus(
        request("POST", "/api/v1/feedback-requests/" + OTHER + "/response"), "secret", 403);
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "time-entries",
        "time-entries/summary",
        "time-entries/monthly-summary",
        "attendance",
        "expenses",
        "expenses/summary"
      })
  void scopesUnfilteredCollectionsAndSummaries(String resource) throws Exception {
    var request = request("GET", "/api/v1/" + resource);
    var response = new MockHttpServletResponse();
    var called = new AtomicBoolean();
    new InternalApiKeyFilter("secret", access, new ObjectMapper())
        .doFilter(
            request,
            response,
            (req, res) -> {
              called.set(true);
              assertThat(req.getParameter("employeeId")).isEqualTo(OWN.toString());
              assertThat(req.getParameterValues("employeeId")).containsExactly(OWN.toString());
            });
    assertThat(called).isTrue();
  }

  @ParameterizedTest
  @ValueSource(strings = {"expenses", "time-entries", "leaves"})
  void deniesOtherUsersResourceMutationsAndAllowsOwn(String resource) throws Exception {
    for (String method : new String[] {"PUT", "DELETE"}) {
      assertStatus(request(method, "/api/v1/" + resource + "/" + OTHER), "secret", 403);
      assertStatus(request(method, "/api/v1/" + resource + "/" + OWN), "secret", 200);
    }
    assertStatus(request("POST", "/api/v1/employees/" + OTHER + "/" + resource), "secret", 403);
    assertStatus(request("POST", "/api/v1/employees/" + OWN + "/" + resource), "secret", 200);
  }

  @Test
  void rejectsCrossUserFiltersIncludingDuplicateParameters() throws Exception {
    var request = request("GET", "/api/v1/time-entries/summary");
    request.addParameter("employeeId", OWN.toString(), OTHER.toString());
    assertStatus(request, "secret", 403);
  }

  @Test
  void rejectsSpoofingAndMissingConfiguration() throws Exception {
    var badKey = request("GET", "/api/v1/employees/me");
    badKey.removeHeader("X-Internal-API-Key");
    badKey.addHeader("X-Internal-API-Key", "attacker");
    assertStatus(badKey, "secret", 401);
    assertStatus(request("GET", "/api/v1/employees/me"), "", 401);
    var missingSubject = request("GET", "/api/v1/employees/me");
    missingSubject.removeHeader("X-Authenticated-Subject");
    assertStatus(missingSubject, "secret", 401);
  }

  @Test
  void filterErrorsUseTheSharedStructuredErrorEnvelope() throws Exception {
    var request = new MockHttpServletRequest("GET", "/api/v1/employees/me");
    var response = new MockHttpServletResponse();
    request.addHeader("X-Internal-API-Key", "wrong");

    new InternalApiKeyFilter("secret", access, new ObjectMapper())
        .doFilter(request, response, (req, res) -> {});

    assertThat(response.getStatus()).isEqualTo(401);
    assertThat(response.getContentAsString())
        .contains("\"error\":{\"code\":\"unauthorized\"")
        .contains("\"description\":\"Authentication is required.\"")
        .contains("\"details\":[]");
  }

  @Test
  void deniesUnlinkedIdentity() throws Exception {
    var request = request("GET", "/api/v1/employees/me");
    request.removeHeader("X-Authenticated-Subject");
    request.addHeader("X-Authenticated-Subject", "unlinked");
    assertStatus(request, "secret", 403);
  }

  @Test
  void blocksManagementAndOtherProfilesEvenWithAdminHeader() throws Exception {
    assertStatus(request("GET", "/api/v1/employees/" + OTHER), "secret", 403);
    assertStatus(request("POST", "/api/v1/employees"), "secret", 403);
    assertStatus(request("PUT", "/api/v1/employees/" + OWN), "secret", 403);
    assertStatus(request("DELETE", "/api/v1/employees/" + OWN), "secret", 403);
    assertStatus(request("PUT", "/api/v1/employees/" + OWN + "/identity"), "secret", 403);
    assertStatus(request("POST", "/api/v1/work-tags"), "secret", 403);
  }

  @Test
  void platformAdminCanUseOnlyTheExplicitAdminEmployeeEndpointsWithoutAnEmployeeLink()
      throws Exception {
    var admin = new MockHttpServletRequest("GET", "/api/v1/admin/employees");
    admin.addHeader("X-Internal-API-Key", "secret");
    admin.addHeader("X-Authenticated-Subject", "UnlinkedAdmin");
    admin.addHeader("X-Authenticated-Roles", "employee, platform_admin");
    var response = new MockHttpServletResponse();
    var called = new AtomicBoolean();
    new InternalApiKeyFilter("secret", access, new ObjectMapper())
        .doFilter(
            admin,
            response,
            (request, servletResponse) -> {
              called.set(true);
              assertThat(request.getAttribute(InternalApiKeyFilter.ADMIN_ATTRIBUTE))
                  .isEqualTo(true);
              assertThat(request.getAttribute(EmployeeAccess.SUBJECT_ATTRIBUTE))
                  .isEqualTo("UnlinkedAdmin");
            });
    assertThat(response.getStatus()).isEqualTo(200);
    assertThat(called).isTrue();

    assertStatus(adminRequest("PUT", "/api/v1/admin/employees/" + OWN), "secret", 200);
    assertStatus(adminRequest("GET", "/api/v1/admin/employees/" + OWN + "/audit"), "secret", 200);
    assertStatus(adminRequest("DELETE", "/api/v1/admin/employees/" + OWN), "secret", 403);
    assertStatus(adminRequest("POST", "/api/v1/admin/employees"), "secret", 200);
    assertStatus(adminRequest("POST", "/api/v1/admin/employees/" + OWN), "secret", 403);
    assertStatus(adminRequest("GET", "/api/v1/employees/me"), "secret", 403);
    String deadLetters =
        com.shreyasks.employeemanagement.integration.outbox.NotificationOutboxConstants
            .ADMIN_DEAD_LETTERS_PATH;
    assertStatus(adminRequest("GET", deadLetters), "secret", 200);
    assertStatus(adminRequest("POST", deadLetters + "/" + APPROVAL + "/replay"), "secret", 200);
    assertStatus(adminRequest("GET", deadLetters + "/" + APPROVAL + "/audit"), "secret", 200);
    assertStatus(adminRequest("DELETE", deadLetters), "secret", 403);
  }

  @Test
  void employeeAndManagerRolesCannotUseAdminEmployeeEndpoints() throws Exception {
    var request = request("GET", "/api/v1/admin/employees");
    request.removeHeader("X-Authenticated-Subject");
    request.addHeader("X-Authenticated-Subject", "UserA");
    request.addHeader("X-Authenticated-Roles", "employee,manager");
    assertStatus(request, "secret", 403);
    assertStatus(request("GET", "/api/v1/admin/notification-outbox/dead-letters"), "secret", 403);
    assertStatus(request("POST", "/api/v1/admin/employees"), "secret", 403);
    assertStatus(managerRequest("POST", "/api/v1/admin/employees"), "secret", 403);
  }

  @Test
  void managersSeeTheirTeamsAttendanceAndEmployeesOnlyTheirOwn() throws Exception {
    String month = "/api/v1/attendance/month";
    String team = "/api/v1/attendance/team";
    assertStatus(request("GET", month), "secret", 200);
    assertStatus(request("GET", team), "secret", 403);
    assertStatus(managerRequest("GET", team), "secret", 200);
    assertStatus(managerRequest("POST", team), "secret", 403);
    assertStatus(managerRequest("GET", team + "/export"), "secret", 403);

    var colleague = request("GET", month);
    colleague.addParameter("employeeId", OTHER.toString());
    assertStatus(colleague, "secret", 403);
    var report = managerRequest("GET", month);
    report.addParameter("employeeId", OTHER.toString());
    assertStatus(report, "secret", 200);
    var stranger = managerRequest("GET", month);
    stranger.addParameter("employeeId", APPROVAL.toString());
    assertStatus(stranger, "secret", 403);

    // Payroll reads anyone's month, for platform administrators only.
    String payroll = "/api/v1/admin/attendance";
    assertStatus(adminRequest("GET", payroll), "secret", 200);
    assertStatus(adminRequest("POST", payroll), "secret", 403);
    assertStatus(adminRequest("GET", payroll + "/" + OTHER), "secret", 403);
    assertStatus(managerRequest("GET", payroll), "secret", 403);
    assertStatus(request("GET", payroll), "secret", 403);
  }

  @ParameterizedTest
  @ValueSource(strings = {"work-tags", "holidays"})
  void onlyPlatformAdminsChangeSharedLists(String list) throws Exception {
    String tags = "/api/v1/admin/" + list;
    String tag = tags + "/" + OTHER;
    assertStatus(adminRequest("GET", tags), "secret", 200);
    assertStatus(adminRequest("POST", tags), "secret", 200);
    assertStatus(adminRequest("PUT", tag), "secret", 200);
    assertStatus(adminRequest("DELETE", tag), "secret", 200);
    assertStatus(adminRequest("DELETE", tags), "secret", 403);
    assertStatus(adminRequest("PUT", tags + "/not-an-id"), "secret", 403);
    for (String method : new String[] {"GET", "POST", "PUT", "DELETE"}) {
      String path = method.equals("GET") || method.equals("POST") ? tags : tag;
      assertStatus(request(method, path), "secret", 403);
      assertStatus(managerRequest(method, path), "secret", 403);
    }
    assertStatus(request("GET", "/api/v1/" + list), "secret", 200);
  }

  @Test
  void onlyPlatformAdminsManageLocations() throws Exception {
    String locations = "/api/v1/admin/locations";
    String based = "/api/v1/admin/employees/" + OTHER + "/base-locations";
    for (String[] call :
        new String[][] {
          {"GET", locations}, {"POST", locations}, {"PUT", locations + "/" + OTHER},
          {"DELETE", locations + "/" + OTHER}, {"GET", based}, {"PUT", based}
        }) {
      assertStatus(adminRequest(call[0], call[1]), "secret", 200);
      assertStatus(managerRequest(call[0], call[1]), "secret", 403);
      assertStatus(request(call[0], call[1]), "secret", 403);
    }
    assertStatus(adminRequest("DELETE", based), "secret", 403);
  }

  @ParameterizedTest
  @ValueSource(strings = {"holidays", "work-tags"})
  void onlyPlatformAdminsImportFiles(String list) throws Exception {
    String path = "/api/v1/admin/" + list + "/import";
    assertStatus(adminRequest("POST", path), "secret", 200);
    assertStatus(adminRequest("GET", path), "secret", 403);
    assertStatus(managerRequest("POST", path), "secret", 403);
    assertStatus(request("POST", path), "secret", 403);
  }

  @Test
  void identityMutationsRequirePlatformAdmin() throws Exception {
    for (String method : new String[] {"PUT", "DELETE"}) {
      String path = "/api/v1/employees/" + OTHER + "/identity";
      assertStatus(request(method, path), "secret", 403);
      assertStatus(managerRequest(method, path), "secret", 403);
      assertStatus(managerRequest(method, "/api/v1/employees/" + OWN + "/identity"), "secret", 403);

      var admin = adminRequest(method, path);
      var response = new MockHttpServletResponse();
      var called = new AtomicBoolean();
      new InternalApiKeyFilter("secret", access, new ObjectMapper())
          .doFilter(
              admin,
              response,
              (request, servletResponse) -> {
                called.set(true);
                assertThat(request.getAttribute(InternalApiKeyFilter.ADMIN_ATTRIBUTE)).isEqualTo(true);
                assertThat(request.getAttribute(EmployeeAccess.EMPLOYEE_ATTRIBUTE)).isNull();
              });
      assertThat(response.getStatus()).isEqualTo(200);
      assertThat(called).isTrue();
    }
  }

  private MockHttpServletRequest adminRequest(String method, String path) {
    var request = new MockHttpServletRequest(method, path);
    request.addHeader("X-Internal-API-Key", "secret");
    request.addHeader("X-Authenticated-Subject", "UnlinkedAdmin");
    request.addHeader("X-Authenticated-Roles", "platform_admin");
    return request;
  }

  private MockHttpServletRequest managerRequest(String method, String path) {
    var request = request(method, path);
    request.addHeader("X-Authenticated-Roles", "employee,manager");
    return request;
  }

  private MockHttpServletRequest request(String method, String path) {
    var request = new MockHttpServletRequest(method, path);
    request.addHeader("X-Internal-API-Key", "secret");
    request.addHeader("X-Authenticated-Subject", "UserA");
    request.addHeader("X-Roles", "platform_admin");
    return request;
  }

  private void assertStatus(MockHttpServletRequest request, String key, int status)
      throws Exception {
    assertStatus(new InternalApiKeyFilter(key, access, new ObjectMapper()), request, status);
  }

  private void assertStatus(
      InternalApiKeyFilter filter, MockHttpServletRequest request, int status) throws Exception {
    var response = new MockHttpServletResponse();
    var called = new AtomicBoolean();
    filter.doFilter(request, response, (req, res) -> called.set(true));
    assertThat(response.getStatus()).isEqualTo(status);
    assertThat(called.get()).isEqualTo(status == 200);
  }
}

package com.shreyasks.employeemanagement.database;

import static org.assertj.core.api.Assertions.assertThat;

import com.shreyasks.employeemanagement.http.TestIdentityProvider;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** Runs the whole service in JWT mode: real tokens, authorization rules and SQL. */
@SpringBootTest(
    webEnvironment = WebEnvironment.RANDOM_PORT,
    properties = {
      "EMPLOYEE_AUTH_MODE=jwt",
      "EMPLOYEE_AUTH_JWT_AUDIENCE=" + TestIdentityProvider.AUDIENCE,
      "EMPLOYEE_AUTH_JWT_ROLES_CLAIM=realm_access.roles",
      "EMPLOYEE_INTERNAL_API_TOKEN=still-configured",
      "employee.notification-outbox.enabled=false",
      "management.server.port=0",
      "logging.file.name=target/jwt-login-test.log"
    })
class JwtLoginDatabaseTest {
  private static final EmbeddedPostgres POSTGRES = start();
  private static final TestIdentityProvider PROVIDER = new TestIdentityProvider();

  @Autowired private ObjectMapper json;

  @Value("${local.server.port}")
  private int port;

  private final HttpClient http = HttpClient.newHttpClient();

  @DynamicPropertySource
  static void settings(DynamicPropertyRegistry registry) {
    registry.add("spring.datasource.url", () -> POSTGRES.getJdbcUrl("postgres", "postgres"));
    registry.add("spring.datasource.username", () -> "postgres");
    registry.add("spring.datasource.password", () -> "postgres");
    registry.add("EMPLOYEE_AUTH_JWT_ISSUER_URI", PROVIDER::issuer);
  }

  @AfterAll
  static void stop() throws Exception {
    PROVIDER.close();
    POSTGRES.close();
  }

  @Test
  void usersSignInWithTokensAndKeepTheirAccessRules() throws Exception {
    String admin = token("admin", "platform_admin");
    String manager = createLinked(admin, "manager-user", "M-1", null);
    String report = createLinked(admin, "report-user", "R-1", manager);
    String outsider = createLinked(admin, "outside-user", "O-1", null);

    String employeeToken = token("report-user");
    assertThat(body(send("GET", "/employees/me", null, employeeToken), 200).get("id").asString())
        .isEqualTo(report);
    body(send("GET", "/employees/" + manager, null, employeeToken), 403);
    body(send("GET", "/admin/employees", null, employeeToken), 403);

    String managerToken = token("manager-user", "manager");
    body(send("GET", "/employees/" + report, null, managerToken), 200);
    body(send("GET", "/employees/" + outsider, null, managerToken), 403);
    // The same person without the role in the token has no manager access.
    body(send("GET", "/employees/" + report, null, token("manager-user")), 403);

    assertThat(body(send("GET", "/employees/me", null, token("stranger")), 403).toString())
        .contains("employee_not_linked");
  }

  @Test
  void gatewayCredentialsDoNotWorkInJwtMode() throws Exception {
    HttpRequest request =
        HttpRequest.newBuilder(URI.create(url("/admin/employees")))
            .header("X-Internal-API-Key", "still-configured")
            .header("X-Authenticated-Subject", "admin")
            .header("X-Authenticated-Roles", "platform_admin")
            .build();
    HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());

    body(response, 401);
    assertThat(response.headers().firstValue("WWW-Authenticate")).hasValue("Bearer");
  }

  @Test
  void gatewayHeadersCannotAddRolesToAToken() throws Exception {
    HttpRequest request =
        HttpRequest.newBuilder(URI.create(url("/admin/employees")))
            .header("Authorization", "Bearer " + token("nobody"))
            .header("X-Internal-API-Key", "still-configured")
            .header("X-Authenticated-Roles", "platform_admin")
            .build();

    body(http.send(request, HttpResponse.BodyHandlers.ofString()), 403);
  }

  @Test
  void probesStayPublic() throws Exception {
    var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/readyz")).build();
    assertThat(http.send(request, HttpResponse.BodyHandlers.ofString()).statusCode()).isEqualTo(200);
  }

  private String createLinked(String admin, String subject, String code, String managerId)
      throws Exception {
    String employee =
        "{\"employeeCode\":\"" + code + "\",\"firstName\":\"Test\",\"lastName\":\"User\","
            + "\"email\":\"" + code + "@example.com\",\"department\":\"Ops\",\"title\":\"Staff\","
            + "\"hireDate\":\"2026-01-05\""
            + (managerId == null ? "" : ",\"managerId\":\"" + managerId + "\"") + "}";
    String request = "{\"reason\":\"Created by the JWT test\",\"employee\":" + employee + "}";
    String id =
        body(send("POST", "/admin/employees", request, admin), 201)
            .get("employee").get("id").asString();
    body(
        send("PUT", "/employees/" + id + "/identity", "{\"identityUserId\":\"" + subject + "\"}", admin),
        200);
    return id;
  }

  private static String token(String subject, String... roles) {
    return PROVIDER.token(
        PROVIDER.claims(subject).claim("realm_access", java.util.Map.of("roles", List.of(roles))));
  }

  private HttpResponse<String> send(String method, String path, String body, String token)
      throws Exception {
    return http.send(
        HttpRequest.newBuilder(URI.create(url(path)))
            .header("Authorization", "Bearer " + token)
            .header("Content-Type", "application/json")
            .method(
                method,
                body == null
                    ? HttpRequest.BodyPublishers.noBody()
                    : HttpRequest.BodyPublishers.ofString(body))
            .build(),
        HttpResponse.BodyHandlers.ofString());
  }

  private JsonNode body(HttpResponse<String> response, int status) {
    assertThat(response.statusCode()).as(response.uri() + " " + response.body()).isEqualTo(status);
    return json.readTree(response.body());
  }

  private String url(String path) {
    return "http://localhost:" + port + "/api/v1" + path;
  }

  private static EmbeddedPostgres start() {
    try {
      return EmbeddedPostgres.start();
    } catch (java.io.IOException error) {
      throw new java.io.UncheckedIOException(error);
    }
  }
}

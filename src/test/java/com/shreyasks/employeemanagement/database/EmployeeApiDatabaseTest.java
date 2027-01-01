package com.shreyasks.employeemanagement.database;

import static org.assertj.core.api.Assertions.assertThat;

import com.shreyasks.employeemanagement.integration.outbox.NotificationOutboxRepository;
import com.shreyasks.employeemanagement.timeentry.TimeEntryMonthlyAggregationService;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** Drives the real HTTP API, authorization filter and SQL against a migrated PostgreSQL. */
@SpringBootTest(
    webEnvironment = WebEnvironment.RANDOM_PORT,
    properties = {
      "app.ui.timezone=Asia/Kolkata",
      "EMPLOYEE_INTERNAL_API_TOKEN=database-test",
      "employee.notification-outbox.enabled=false",
      "management.server.port=0",
      "logging.file.name=target/database-test.log"
    })
class EmployeeApiDatabaseTest {

  private static final EmbeddedPostgres POSTGRES = start();
  private static final String ADMIN = "admin-subject";

  @Autowired private JdbcTemplate jdbc;
  @Autowired private ObjectMapper json;
  @Autowired private TimeEntryMonthlyAggregationService aggregation;
  @Autowired private NotificationOutboxRepository outbox;

  @Value("${local.server.port}")
  private int port;

  private final HttpClient http = HttpClient.newHttpClient();
  private final String run = UUID.randomUUID().toString().substring(0, 8);
  private String manager;
  private String employee;
  private String peer;

  @DynamicPropertySource
  static void database(DynamicPropertyRegistry registry) {
    registry.add("spring.datasource.url", () -> POSTGRES.getJdbcUrl("postgres", "postgres"));
    registry.add("spring.datasource.username", () -> "postgres");
    registry.add("spring.datasource.password", () -> "postgres");
  }

  @AfterAll
  static void stop() throws Exception {
    POSTGRES.close();
  }

  @BeforeEach
  void aManagerWithTwoReports() {
    jdbc.update("INSERT INTO work_tags (name, description) VALUES ('ops', '') ON CONFLICT DO NOTHING");
    manager = createEmployee("mgr", null);
    employee = createEmployee("emp", manager);
    peer = createEmployee("peer", manager);
  }

  @Test
  void workEntriesFollowTheIndianCalendar() {
    JsonNode early = addWork(employee, "2026-07-31T20:30:00Z", "2026-07-31T22:30:00Z", 201);
    addWork(employee, "2026-08-03T03:30:00Z", "2026-08-03T07:30:00Z", 201);
    JsonNode afternoon = addWork(employee, "2026-08-03T08:30:00Z", "2026-08-03T11:30:00Z", 201);

    JsonNode days = attendance("2026-08-01", "2026-08-31");
    assertThat(days).hasSize(2);
    assertThat(days.get(0).get("attendanceDate").asString()).isEqualTo("2026-08-01");
    assertThat(days.get(1).get("totalWorkedHours").asDouble()).isEqualTo(7);
    assertThat(days.get(1).get("workEntryCount").asInt()).isEqualTo(2);

    String august = "from=2026-07-31T18:30:00Z&to=2026-08-31T18:30:00Z";
    JsonNode page = asEmployee("GET", "/api/v1/time-entries?limit=2&" + august, null, 200);
    assertThat(page.get("timeEntries")).hasSize(2);
    assertThat(page.get("pagination").get("total").asInt()).isEqualTo(3);

    // The same totals before the nightly job (from entries) and after it (from the rollup).
    assertAugustTotals(august);
    assertThat(aggregation.aggregateDaily()).isTrue();
    assertThat(
            jdbc.queryForObject(
                "SELECT SUM(entry_count) FROM employee_monthly_time_entry_aggregates "
                    + "WHERE employee_id = ?::uuid AND entry_month = '2026-08-01'",
                Long.class,
                employee))
        .isEqualTo(3);
    assertAugustTotals(august);

    String id = afternoon.get("id").asString();
    asEmployee(
        "PUT", "/api/v1/time-entries/" + id, work("2026-08-04T03:30:00Z", "2026-08-04T05:30:00Z"), 200);
    assertThat(attendance("2026-08-01", "2026-08-31")).hasSize(3);
    asEmployee("DELETE", "/api/v1/time-entries/" + id, null, 204);
    asEmployee("DELETE", "/api/v1/time-entries/" + early.get("id").asString(), null, 204);
    assertThat(attendance("2026-08-01", "2026-08-31")).hasSize(1);
  }

  @Test
  void administratorsManageTheTagsEmployeesRecordWorkWith() {
    String tags = "/api/v1/admin/work-tags";
    String name = "field " + run;
    JsonNode created =
        asAdmin("POST", tags, "{\"name\":\" Field " + run.toUpperCase() + " \",\"description\":\"On site\"}", 201);
    assertThat(created.get("name").asString()).isEqualTo(name);
    assertError(asAdmin("POST", tags, "{\"name\":\"" + name + "\"}", 409), "work_tag_conflict");
    assertError(asAdmin("POST", tags, "{\"name\":\" \"}", 400), "validation_failed");
    assertThat(asEmployee("GET", "/api/v1/work-tags", null, 200).toString()).contains(name);

    String entries = "/api/v1/employees/" + employee + "/time-entries";
    String body = work("2026-08-03T03:30:00Z", "2026-08-03T04:30:00Z").replace("\"ops\"", "\"" + name + "\"");
    asEmployee("POST", entries, body, 201);

    String path = tags + "/" + created.get("id").asString();
    JsonNode renamed = asAdmin("PUT", path, "{\"name\":\"site " + run + "\"}", 200);
    assertThat(renamed.get("description").asString()).isEmpty();
    asAdmin("DELETE", path, null, 204);
    assertError(asAdmin("DELETE", path, null, 404), "work_tag_not_found");

    // A removed tag takes no new work; work already recorded keeps it.
    assertError(asEmployee("POST", entries, body.replace("08-03", "08-04"), 400), "validation_failed");
    assertThat(asEmployee("GET", "/api/v1/time-entries?tag=" + name.replace(" ", "%20"), null, 200)
            .get("timeEntries"))
        .hasSize(1);
  }

  @Test
  void everyDayOfTheMonthGetsAnAttendanceStatus() {
    String holidays = "/api/v1/admin/holidays";
    JsonNode holiday = asAdmin("POST", holidays, "{\"date\":\"2026-06-09\",\"name\":\" Local fair \"}", 201);
    assertThat(holiday.get("name").asString()).isEqualTo("Local fair");
    assertError(
        asAdmin("POST", holidays, "{\"date\":\"2026-06-09\",\"name\":\"Again\"}", 409), "holiday_conflict");
    assertError(
        asAdmin("POST", holidays, "{\"date\":\"09/06/2026\",\"name\":\"Bad\"}", 400), "validation_failed");

    // Monday full, Tuesday half in two parts, Wednesday too short, Saturday worked.
    addWork(employee, "2026-06-01T03:30:00Z", "2026-06-01T11:30:00Z", 201);
    addWork(employee, "2026-06-02T03:30:00Z", "2026-06-02T05:30:00Z", 201);
    addWork(employee, "2026-06-02T07:30:00Z", "2026-06-02T09:30:00Z", 201);
    addWork(employee, "2026-06-03T03:30:00Z", "2026-06-03T06:30:00Z", 201);
    addWork(employee, "2026-06-06T03:30:00Z", "2026-06-06T11:30:00Z", 201);
    String leave =
        asEmployee(
                "POST",
                "/api/v1/employees/" + employee + "/leaves",
                "{\"startDate\":\"2026-06-08\",\"endDate\":\"2026-06-10\",\"leaveType\":\"unpaid\",\"reason\":\"Trip\"}",
                201)
            .get("id")
            .asString();
    String own = "/api/v1/attendance/month?month=2026-06";
    assertThat(dayStatus(asEmployee("GET", own, null, 200), 8)).isEqualTo("ABSENT");
    asManager("POST", "/api/v1/approvals/leaves/" + leave, "{\"decision\":\"APPROVE\"}", 200);
    // A holiday inside approved leave is not a leave day, so work on it is accepted.
    addWork(employee, "2026-06-09T03:30:00Z", "2026-06-09T05:30:00Z", 201);

    JsonNode month = asEmployee("GET", own, null, 200);
    assertThat(month.get("employeeId").asString()).isEqualTo(employee);
    assertThat(month.get("days")).hasSize(30);
    assertThat(dayStatus(month, 1)).isEqualTo("PRESENT");
    assertThat(dayStatus(month, 2)).isEqualTo("HALF_DAY");
    assertThat(dayStatus(month, 3)).isEqualTo("ABSENT");
    assertThat(dayStatus(month, 6)).isEqualTo("WEEKEND");
    assertThat(dayStatus(month, 8)).isEqualTo("LEAVE");
    assertThat(month.get("days").get(7).get("leaveType").asString()).isEqualTo("unpaid");
    assertThat(dayStatus(month, 9)).isEqualTo("HOLIDAY");
    assertThat(month.get("days").get(8).get("holidayName").asString()).isEqualTo("Local fair");
    JsonNode totals = month.get("totals");
    assertThat(totals.get("present").asInt()).isEqualTo(1);
    assertThat(totals.get("halfDay").asInt()).isEqualTo(1);
    assertThat(totals.get("leave").asInt()).isEqualTo(2);
    assertThat(totals.get("holiday").asInt()).isEqualTo(1);
    assertThat(totals.get("weekend").asInt()).isEqualTo(8);
    assertThat(totals.get("absent").asInt()).isEqualTo(17);
    assertThat(totals.get("daysOffWorked").asInt()).isEqualTo(2);
    assertThat(totals.get("workedHours").asDouble()).isEqualTo(25);

    // What payroll is calculated from: the same month, with the weekday setting on each day.
    String payroll = "/api/v1/admin/attendance?employeeId=" + employee + "&month=2026-06";
    assertThat(asAdmin("GET", payroll, null, 200).toString()).isEqualTo(month.toString());
    assertThat(month.get("days").get(5).get("workingDay").asBoolean()).isFalse();
    assertThat(month.get("days").get(8).get("workingDay").asBoolean()).isTrue();

    String team = "/api/v1/attendance/team?month=";
    JsonNode june = asManager("GET", team + "2026-06", null, 200).get("employees");
    assertThat(june).hasSize(2);
    assertThat(june.get(0).toString()).isEqualTo(month.toString());
    assertThat(june.get(1).get("employeeId").asString()).isEqualTo(peer);
    // Both reports were hired on 15 January 2024.
    assertThat(asManager("GET", team + "2023-12", null, 200).get("employees")).isEmpty();
    asEmployee("GET", team + "2026-06", null, 403);
    asEmployee("GET", "/api/v1/attendance/month?month=2026-06&employeeId=" + peer, null, 403);
    assertError(asManager("GET", team + "2026-13", null, 400), "invalid_query_parameter");

    String path = holidays + "/" + holiday.get("id").asString();
    asAdmin("PUT", path, "{\"date\":\"2026-06-11\",\"name\":\"Moved fair\"}", 200);
    assertThat(asEmployee("GET", "/api/v1/holidays", null, 200).toString()).contains("Moved fair");
    month = asEmployee("GET", own, null, 200);
    assertThat(dayStatus(month, 9)).isEqualTo("LEAVE");
    assertThat(dayStatus(month, 11)).isEqualTo("HOLIDAY");
    asAdmin("DELETE", path, null, 204);
    assertError(asAdmin("DELETE", path, null, 404), "holiday_not_found");
  }

  @Test
  void theBaseLocationDecidesHolidaysAndWorkingDays() {
    String locations = "/api/v1/admin/locations";
    String holidays = "/api/v1/admin/holidays";
    String city = "{\"countryCode\":\"in\",\"name\":\" Bengaluru " + run + " \"}";
    JsonNode bengaluru = asAdmin("POST", locations, city, 201);
    assertThat(bengaluru.get("countryCode").asString()).isEqualTo("IN");
    assertThat(bengaluru.has("workingDays")).isFalse();
    assertError(asAdmin("POST", locations, city.toUpperCase().replace("COUNTRYCODE", "countryCode").replace("NAME", "name"), 409), "location_conflict");
    assertError(asAdmin("POST", locations, "{\"countryCode\":\"XX\",\"name\":\"A\"}", 400), "validation_failed");
    asAdmin("POST", locations, "{\"countryCode\":\"IN\",\"name\":\"A\",\"workingDays\":[]}", 400);
    asAdmin("POST", locations, "{\"countryCode\":\"IN\",\"name\":\"A\",\"workingDays\":[\"FUNDAY\"]}", 400);
    String here = bengaluru.get("id").asString();
    String dubai =
        asAdmin(
                "POST",
                locations,
                "{\"countryCode\":\"AE\",\"name\":\"Dubai " + run
                    + "\",\"workingDays\":[\"SUNDAY\",\"MONDAY\",\"TUESDAY\",\"WEDNESDAY\",\"THURSDAY\"]}",
                201)
            .get("id").asString();
    assertThat(asAdmin("GET", locations, null, 200).toString()).contains("Dubai " + run, "SUNDAY");

    // The same date can hold one holiday for each region.
    String national = "{\"date\":\"2025-03-05\",\"name\":\"National\",\"countryCode\":\"IN\"}";
    asAdmin("POST", holidays, national, 201);
    assertError(asAdmin("POST", holidays, national, 409), "holiday_conflict");
    String local = "{\"date\":\"2025-03-05\",\"name\":\"Local\",\"locationId\":\"" + here + "\"}";
    asAdmin("POST", holidays, local, 201);
    assertError(asAdmin("POST", holidays, local.replace("\"date", "\"countryCode\":\"IN\",\"date"), 400), "validation_failed");
    assertError(asAdmin("POST", holidays, local.replace(here, employee), 400), "validation_failed");
    asAdmin("POST", holidays, "{\"date\":\"2025-03-14\",\"name\":\"Holi\",\"countryCode\":\"IN\"}", 201);
    asAdmin("POST", holidays, "{\"date\":\"2025-03-19\",\"name\":\"Company day\"}", 201);
    String file = "{\"year\":2025,\"countryCode\":\"AE\",\"holidays\":[{\"date\":\"2025-03-12\",\"name\":\"Eid\"}]}";
    assertThat(asAdmin("POST", holidays + "/import", file, 200).get("added").asInt()).isEqualTo(1);
    assertThat(asAdmin("POST", holidays + "/import", file, 200).get("unchanged").asInt()).isEqualTo(1);

    // Bengaluru first, then Dubai from Monday 10 March.
    String path = "/api/v1/admin/employees/" + employee + "/base-locations";
    String moves =
        "{\"reason\":\"Moved to the Dubai office\",\"baseLocations\":["
            + "{\"locationId\":\"" + here + "\",\"effectiveFrom\":\"2024-01-15\"},"
            + "{\"locationId\":\"" + dubai + "\",\"effectiveFrom\":\"2025-03-10\"}]}";
    assertError(asAdmin("PUT", path, moves.replace("2025-03-10", "2024-01-15"), 400), "validation_failed");
    assertError(asAdmin("PUT", path, moves.replace(dubai, employee), 400), "validation_failed");
    assertError(asAdmin("PUT", path, moves.replace("Moved to the Dubai office", "short"), 400), "validation_failed");
    assertThat(asAdmin("GET", path, null, 200)).isEmpty();
    asAdmin("PUT", path.replace(employee, here), moves, 404);
    assertThat(asAdmin("PUT", path, moves, 200).get(0).get("name").asString()).isEqualTo("Dubai " + run);
    assertThat(asAdmin("PUT", path, moves, 200)).hasSize(2);
    assertThat(asAdmin("GET", "/api/v1/admin/employees/" + employee + "/audit", null, 200).toString())
        .contains("employee.base_location_changed", "Moved to the Dubai office");
    assertThat(asEmployee("GET", "/api/v1/employees/me", null, 200).get("baseLocation").get("countryCode").asString())
        .isEqualTo("AE");

    JsonNode march = asEmployee("GET", "/api/v1/attendance/month?month=2025-03", null, 200);
    assertThat(march.get("days").get(4).get("holidayName").asString()).isEqualTo("Local");
    assertThat(dayStatus(march, 7)).isEqualTo("ABSENT");
    assertThat(dayStatus(march, 9)).isEqualTo("WEEKEND");
    assertThat(march.get("days").get(11).get("holidayName").asString()).isEqualTo("Eid");
    assertThat(dayStatus(march, 14)).isEqualTo("WEEKEND");
    assertThat(march.get("days").get(13).get("workingDay").asBoolean()).isFalse();
    assertThat(dayStatus(march, 16)).isEqualTo("ABSENT");
    assertThat(march.get("days").get(15).get("workingDay").asBoolean()).isTrue();
    assertThat(dayStatus(march, 19)).isEqualTo("HOLIDAY");
    // In the same team view, a colleague without a base location keeps the company's week.
    JsonNode team = asManager("GET", "/api/v1/attendance/team?month=2025-03", null, 200).get("employees");
    assertThat(team.get(0).toString()).isEqualTo(march.toString());
    assertThat(dayStatus(team.get(1), 5)).isEqualTo("ABSENT");
    assertThat(dayStatus(team.get(1), 16)).isEqualTo("WEEKEND");
    assertThat(dayStatus(team.get(1), 19)).isEqualTo("HOLIDAY");

    // Leave does not cover Dubai's Friday, but does cover its Sunday.
    String leave =
        asEmployee(
                "POST",
                "/api/v1/employees/" + employee + "/leaves",
                "{\"startDate\":\"2025-03-13\",\"endDate\":\"2025-03-17\",\"leaveType\":\"annual\",\"reason\":\"Trip\"}",
                201)
            .get("id").asString();
    asManager("POST", "/api/v1/approvals/leaves/" + leave, "{\"decision\":\"APPROVE\"}", 200);
    addWork(employee, "2025-03-14T03:30:00Z", "2025-03-14T04:30:00Z", 201);
    assertError(addWork(employee, "2025-03-16T03:30:00Z", "2025-03-16T04:30:00Z", 409), "time_entry_on_leave");

    assertError(asAdmin("DELETE", locations + "/" + dubai, null, 409), "location_in_use");
    asAdmin("PUT", locations + "/" + dubai, "{\"countryCode\":\"AE\",\"name\":\"Abu Dhabi " + run + "\"}", 200);
    assertThat(dayStatus(asEmployee("GET", "/api/v1/attendance/month?month=2025-03", null, 200), 16)).isEqualTo("WEEKEND");
    asAdmin("PUT", path, "{\"reason\":\"Entered by mistake\",\"baseLocations\":[]}", 200);
    asAdmin("DELETE", locations + "/" + dubai, null, 204);
    assertError(asAdmin("DELETE", locations + "/" + dubai, null, 404), "location_not_found");

    // A new employee can start with a base location, from the hire date.
    String created =
        "{\"reason\":\"Set up for a database test\",\"baseLocationId\":\"" + here + "\",\"employee\":"
            + employeeJson("based", manager) + "}";
    assertThat(asAdmin("POST", "/api/v1/admin/employees", created, 201).get("employee").get("baseLocation")
            .get("effectiveFrom").asString())
        .isEqualTo("2024-01-15");
    assertError(
        asAdmin("POST", "/api/v1/admin/employees", created.replace(here, manager).replace("based", "lost"), 400),
        "validation_failed");
  }

  @Test
  void administratorsImportAYearOfHolidays() {
    String holidays = "/api/v1/admin/holidays";
    String path = holidays + "/import";
    asAdmin("POST", holidays, "{\"date\":\"2031-01-01\",\"name\":\"New Year\"}", 201);
    asAdmin("POST", holidays, "{\"date\":\"2031-08-15\",\"name\":\"Independence\"}", 201);
    asAdmin("POST", holidays, "{\"date\":\"2031-12-31\",\"name\":\"Not in the file\"}", 201);
    String republicDay = "{\"date\":\"2031-01-26\",\"name\":\" Republic Day \"}";
    String file =
        "{\"year\":2031,\"holidays\":[" + republicDay
            + ",{\"date\":\"2031-01-01\",\"name\":\"New Year\"}"
            + ",{\"date\":\"2031-08-15\",\"name\":\"Independence Day\"}]}";

    // One bad entry keeps the whole file out.
    for (String bad :
        new String[] {
          "{\"date\":\"2032-01-26\",\"name\":\"Other year\"}",
          "{\"date\":\"2031-02-30\",\"name\":\"No such day\"}",
          "{\"date\":\"2031-03-01\",\"name\":\" \"}",
          "null",
          republicDay
        }) {
      assertError(
          asAdmin("POST", path, "{\"year\":2031,\"holidays\":[" + republicDay + "," + bad + "]}", 400),
          "validation_failed");
    }
    assertError(asAdmin("POST", path, "{\"year\":2031,\"holidays\":[]}", 400), "validation_failed");
    assertError(asAdmin("POST", path, "{\"holidays\":[" + republicDay + "]}", 400), "validation_failed");
    assertThat(asAdmin("GET", holidays, null, 200).toString()).doesNotContain("2031-01-26");

    assertThat(asAdmin("POST", path, file, 200).toString())
        .isEqualTo("{\"year\":2031,\"added\":1,\"renamed\":1,\"unchanged\":1}");
    assertThat(asAdmin("GET", holidays, null, 200).toString())
        .contains("\"Republic Day\"", "\"Independence Day\"", "Not in the file")
        .doesNotContain("\"Independence\"");
    assertThat(asAdmin("POST", path, file, 200).get("unchanged").asInt()).isEqualTo(3);
  }

  @Test
  void administratorsImportWorkTags() {
    String tags = "/api/v1/admin/work-tags";
    String path = tags + "/import";
    asAdmin("POST", tags, "{\"name\":\"import kept\",\"description\":\"Keep me\"}", 201);
    asAdmin("POST", tags, "{\"name\":\"import changed\",\"description\":\"Old text\"}", 201);
    asAdmin("POST", tags, "{\"name\":\"import absent\",\"description\":\"Not in the file\"}", 201);
    String added = "{\"name\":\" Import Added \",\"description\":\" On site \"}";
    String file =
        "{\"workTags\":[" + added
            + ",{\"name\":\"Import Kept\"}"
            + ",{\"name\":\"import changed\",\"description\":\"New text\"}]}";

    // One bad entry keeps the whole file out.
    for (String bad :
        new String[] {
          "{\"name\":\" \"}",
          "{\"description\":\"No name\"}",
          "{\"name\":\"" + "x".repeat(65) + "\"}",
          "null",
          "{\"name\":\"IMPORT ADDED\"}"
        }) {
      assertError(
          asAdmin("POST", path, "{\"workTags\":[" + added + "," + bad + "]}", 400),
          "validation_failed");
    }
    assertError(asAdmin("POST", path, "{\"workTags\":[]}", 400), "validation_failed");
    assertThat(asAdmin("GET", tags, null, 200).toString()).doesNotContain("import added");

    assertThat(asAdmin("POST", path, file, 200).toString())
        .isEqualTo("{\"added\":1,\"updated\":1,\"unchanged\":1}");
    assertThat(asAdmin("GET", tags, null, 200).toString())
        .contains("\"import added\"", "\"On site\"", "Keep me", "New text", "Not in the file")
        .doesNotContain("Old text");
    assertThat(asAdmin("POST", path, file, 200).get("unchanged").asInt()).isEqualTo(3);

    // An empty description, unlike a missing one, clears the current text.
    String cleared = "{\"workTags\":[{\"name\":\"import kept\",\"description\":\"\"}]}";
    assertThat(asAdmin("POST", path, cleared, 200).get("updated").asInt()).isEqualTo(1);
    assertThat(asAdmin("GET", tags, null, 200).toString()).doesNotContain("Keep me");
  }

  private static String dayStatus(JsonNode month, int day) {
    return month.get("days").get(day - 1).get("status").asString();
  }

  @Test
  void refusesInvalidWorkAndKeepsNothingFromIt() {
    addWork(employee, "2026-08-03T18:30:00Z", "2026-08-04T10:30:00Z", 201);
    assertError(addWork(employee, "2026-08-04T09:30:00Z", "2026-08-04T11:30:00Z", 409), "time_entry_overlap");
    // 16 hours already worked on 4 August; 9 more pass 24.
    assertError(addWork(employee, "2026-08-04T18:00:00Z", "2026-08-05T03:00:00Z", 409), "time_entry_day_limit");
    assertError(addWork(employee, "2099-08-04T09:30:00Z", "2099-08-04T11:30:00Z", 400), "validation_failed");
    assertError(addWork(employee, "2026-08-10T00:00:00Z", "2026-08-10T16:30:00Z", 400), "validation_failed");

    JsonNode days = attendance("2026-08-01", "2026-08-31");
    assertThat(days).hasSize(1);
    assertThat(days.get(0).get("totalWorkedHours").asDouble()).isEqualTo(16);
  }

  @Test
  void approvedLeaveBlocksWorkOnWorkingDaysOnly() {
    String body =
        "{\"startDate\":\"2026-08-07\",\"endDate\":\"2026-08-10\",\"leaveType\":\"annual\",\"reason\":\"Trip\"}";
    JsonNode leave = asEmployee("POST", "/api/v1/employees/" + employee + "/leaves", body, 201);
    String id = leave.get("id").asString();
    asEmployee("PUT", "/api/v1/leaves/" + id, body, 200);
    assertThat(asManager("GET", "/api/v1/approvals", null, 200)).hasSize(1);
    asManager("POST", "/api/v1/approvals/leaves/" + id, "{\"decision\":\"APPROVE\"}", 200);
    assertThat(
            asEmployee(
                "GET",
                "/api/v1/employees/" + employee + "/leaves?from=2026-08-01&to=2026-08-31",
                null,
                200))
        .hasSize(1);

    assertError(addWork(employee, "2026-08-07T03:30:00Z", "2026-08-07T04:30:00Z", 409), "time_entry_on_leave");
    addWork(employee, "2026-08-08T03:30:00Z", "2026-08-08T04:30:00Z", 201);

    JsonNode second =
        asEmployee("POST", "/api/v1/employees/" + employee + "/leaves", body.replace("2026-08", "2026-09"), 201);
    asEmployee("DELETE", "/api/v1/leaves/" + second.get("id").asString(), null, 204);
  }

  @Test
  void expensesCanBeSubmittedDecidedAndSummarized() {
    String body =
        "{\"expenseDate\":\"2026-08-05\",\"amount\":120.50,\"currency\":\"INR\",\"description\":\"Taxi\",\"expenseTag\":\"travel\"}";
    String path = "/api/v1/employees/" + employee + "/expenses";
    String first = asEmployee("POST", path, body, 201).get("id").asString();
    String second = asEmployee("POST", path, body, 201).get("id").asString();
    String third = asEmployee("POST", path, body, 201).get("id").asString();
    asEmployee("PUT", "/api/v1/expenses/" + first, body.replace("120.50", "99.99"), 200);
    asManager("POST", "/api/v1/approvals/expenses/" + first, "{\"decision\":\"APPROVE\"}", 200);
    asManager(
        "POST", "/api/v1/approvals/expenses/" + second, "{\"decision\":\"REJECT\",\"comment\":\"No bill\"}", 200);
    asEmployee("DELETE", "/api/v1/expenses/" + third, null, 204);

    String range = "from=2026-08-01&to=2026-09-01";
    assertThat(asEmployee("GET", "/api/v1/expenses?" + range, null, 200).get("pagination").get("total").asInt())
        .isEqualTo(3);
    JsonNode summary = asEmployee("GET", "/api/v1/expenses/summary?currency=INR&" + range, null, 200);
    assertThat(summary.toString()).contains("99.99");
  }

  @Test
  void adminAndManagerEmployeeChangesWork() {
    JsonNode current = asAdmin("GET", "/api/v1/admin/employees/" + employee, null, 200);
    String corrected = employeeJson("emp", manager).replace("Operations", "Finance");
    String request =
        "{\"reason\":\"Moved to another department\",\"expectedUpdatedAt\":\""
            + current.get("updatedAt").asString() + "\",\"employee\":" + corrected + "}";
    asAdmin("PUT", "/api/v1/admin/employees/" + employee, request, 200);
    assertError(asAdmin("PUT", "/api/v1/admin/employees/" + employee, request, 409), "stale_employee_record");
    assertThat(asAdmin("GET", "/api/v1/admin/employees/" + employee + "/audit", null, 200).toString())
        .contains("Moved to another department");
    asAdmin("GET", "/api/v1/admin/employees?q=" + run + "&department=Finance&status=active", null, 200);

    asManager("PUT", "/api/v1/employees/" + employee, corrected.replace("Lead", "Senior lead"), 200);
    assertThat(asManager("GET", "/api/v1/employees", null, 200).toString()).contains("Senior lead");
    asEmployee("GET", "/api/v1/employees/me", null, 200);
    asAdmin("DELETE", "/api/v1/employees/" + employee + "/identity", null, 200);
    asManager("DELETE", "/api/v1/employees/" + employee, null, 204);
  }

  @Test
  void feedbackAndTheNotificationOutboxWork() {
    String body =
        "{\"category\":\"general\",\"subject\":\"Review\",\"prompt\":\"How was it?\",\"reviewerIds\":[\"" + peer + "\"]}";
    asManager("POST", "/api/v1/employees/" + employee + "/feedback-requests", body, 201);
    JsonNode assigned = call("GET", "/api/v1/feedback/assigned", null, "peer" + run, "employee", 200);
    assertThat(assigned).hasSize(1);
    call(
        "POST",
        "/api/v1/feedback-requests/" + assigned.get(0).get("id").asString() + "/response",
        "{\"message\":\"Very good\"}",
        "peer" + run,
        "employee",
        200);
    assertThat(asEmployee("GET", "/api/v1/feedback/received", null, 200)).hasSize(1);
    assertThat(asManager("GET", "/api/v1/feedback/given", null, 200)).hasSize(1);

    var claimed = outbox.claimBatch(100);
    assertThat(claimed).isNotEmpty();
    outbox.markFailed(claimed.getFirst().id(), 1, 5, "broker down");
    outbox.markFailed(claimed.getFirst().id(), 5, 5, "broker down");
    claimed.stream().skip(1).forEach(message -> outbox.markPublished(message.id()));
    assertThat(outbox.countDeadLetters()).isEqualTo(1);
    assertThat(outbox.oldestPendingAgeSeconds()).isGreaterThanOrEqualTo(0);
    asAdmin("GET", deadLettersPath(), null, 200);
    asAdmin(
        "POST",
        deadLettersPath() + "/" + claimed.getFirst().id() + "/replay",
        "{\"reason\":\"Broker is back up\"}",
        -1);
    assertThat(outbox.countDeadLetters()).isZero();
    assertThat(asAdmin("GET", deadLettersPath() + "/" + claimed.getFirst().id() + "/audit", null, 200).toString())
        .contains("Broker is back up");
  }

  private static String deadLettersPath() {
    return com.shreyasks.employeemanagement.integration.outbox.NotificationOutboxConstants
        .ADMIN_DEAD_LETTERS_PATH;
  }

  private void assertAugustTotals(String range) {
    JsonNode summary = asEmployee("GET", "/api/v1/time-entries/summary?tag=ops&" + range, null, 200);
    assertThat(summary.get("totalHours").asDouble()).isEqualTo(9);
    assertThat(summary.get("byDay").get(0).get("date").asString()).isEqualTo("2026-08-01");
    assertThat(summary.get("byMonth")).hasSize(1);
    JsonNode monthly =
        asEmployee("GET", "/api/v1/time-entries/monthly-summary?fromMonth=2026-07&toMonth=2026-08", null, 200);
    assertThat(monthly.get("byMonth")).hasSize(1);
    assertThat(monthly.get("byMonth").get(0).get("month").asString()).isEqualTo("2026-08");
    assertThat(monthly.get("byMonth").get(0).get("totalHours").asDouble()).isEqualTo(9);
  }

  private static void assertError(JsonNode response, String code) {
    assertThat(response.toString()).contains("\"" + code + "\"");
  }

  private JsonNode attendance(String from, String to) {
    return asEmployee("GET", "/api/v1/attendance?from=" + from + "&to=" + to, null, 200)
        .get("attendanceRecords");
  }

  private JsonNode addWork(String employeeId, String start, String end, int status) {
    return asEmployee(
        "POST", "/api/v1/employees/" + employeeId + "/time-entries", work(start, end), status);
  }

  private static String work(String start, String end) {
    return "{\"startTime\":\"" + start + "\",\"endTime\":\"" + end
        + "\",\"workDescription\":\"Work\",\"workTag\":\"ops\"}";
  }

  private String createEmployee(String name, String managerId) {
    String id =
        asAdmin(
                "POST",
                "/api/v1/admin/employees",
                "{\"reason\":\"Set up for a database test\",\"employee\":" + employeeJson(name, managerId) + "}",
                201)
            .get("employee")
            .get("id")
            .asString();
    asAdmin(
        "PUT", "/api/v1/employees/" + id + "/identity", "{\"identityUserId\":\"" + name + run + "\"}", 200);
    return id;
  }

  private String employeeJson(String name, String managerId) {
    return "{\"employeeCode\":\"" + name + run + "\",\"firstName\":\"" + name + "\",\"lastName\":\"Test\","
        + "\"email\":\"" + name + run + "@example.test\",\"department\":\"Operations\",\"title\":\"Lead\","
        + (managerId == null ? "" : "\"managerId\":\"" + managerId + "\",")
        + "\"hireDate\":\"2024-01-15\",\"skillTags\":[\"ops\"],"
        + "\"emergencyContact\":{\"name\":\"C\",\"phone\":\"1\",\"relationship\":\"Friend\"}}";
  }

  private JsonNode asEmployee(String method, String path, String body, int status) {
    return call(method, path, body, "emp" + run, "employee", status);
  }

  /** Managers must name an employee on shared lists, so only unfiltered paths are used here. */
  private JsonNode asManager(String method, String path, String body, int status) {
    return call(method, path, body, "mgr" + run, "employee,manager", status);
  }

  private JsonNode asAdmin(String method, String path, String body, int status) {
    return call(method, path, body, ADMIN, "platform_admin", status);
  }

  private JsonNode call(
      String method, String path, String body, String subject, String roles, int status) {
    try {
      HttpRequest request =
          HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
              .header("X-Internal-API-Key", "database-test")
              .header("X-Authenticated-Subject", subject)
              .header("X-Authenticated-Roles", roles)
              .header("Content-Type", "application/json")
              .method(
                  method,
                  body == null
                      ? HttpRequest.BodyPublishers.noBody()
                      : HttpRequest.BodyPublishers.ofString(body))
              .build();
      HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
      assertThat(response.statusCode())
          .as(method + " " + path + " -> " + response.body())
          .satisfies(code -> {
            if (status < 0) assertThat(code).isBetween(200, 299);
            else assertThat(code).isEqualTo(status);
          });
      return response.body().isEmpty() ? null : json.readTree(response.body());
    } catch (java.io.IOException error) {
      throw new java.io.UncheckedIOException(error);
    } catch (InterruptedException error) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException(error);
    }
  }

  private static EmbeddedPostgres start() {
    try {
      return EmbeddedPostgres.start();
    } catch (java.io.IOException error) {
      throw new java.io.UncheckedIOException(error);
    }
  }
}

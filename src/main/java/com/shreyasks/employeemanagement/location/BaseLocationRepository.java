package com.shreyasks.employeemanagement.location;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class BaseLocationRepository {

  private final NamedParameterJdbcTemplate jdbc;

  /** Newest first. */
  List<BaseLocation> list(UUID employeeId) {
    return jdbc.query(
        "SELECT l.id, l.country_code, l.name, b.effective_from FROM employee_base_locations b "
            + "JOIN locations l ON l.id = b.location_id WHERE b.employee_id = :employeeId "
            + "ORDER BY b.effective_from DESC",
        Map.of("employeeId", employeeId),
        (result, row) ->
            new BaseLocation(
                result.getObject("id", UUID.class),
                result.getString("country_code"),
                result.getString("name"),
                result.getObject("effective_from", LocalDate.class)));
  }

  public void add(UUID employeeId, UUID locationId, LocalDate effectiveFrom) {
    jdbc.update(
        "INSERT INTO employee_base_locations (employee_id, location_id, effective_from) "
            + "VALUES (:employeeId, :locationId, :effectiveFrom)",
        Map.of(
            "employeeId", employeeId, "locationId", locationId, "effectiveFrom", effectiveFrom));
  }

  /** Locks the employee, so that two replacements at once do not mix. */
  void clear(UUID employeeId) {
    jdbc.queryForList(
        "SELECT id FROM employees WHERE id = :employeeId FOR UPDATE",
        Map.of("employeeId", employeeId));
    jdbc.update(
        "DELETE FROM employee_base_locations WHERE employee_id = :employeeId",
        Map.of("employeeId", employeeId));
  }

  /** Every period that starts by the date, newest first. */
  public List<Period> periodsUntil(Collection<UUID> employeeIds, LocalDate until) {
    return jdbc.query(
        "SELECT b.employee_id, b.effective_from, l.id, l.country_code, l.working_days "
            + "FROM employee_base_locations b JOIN locations l ON l.id = b.location_id "
            + "WHERE b.employee_id IN (:ids) AND b.effective_from <= :until "
            + "ORDER BY b.effective_from DESC",
        Map.of("ids", employeeIds, "until", until),
        (result, row) ->
            new Period(
                result.getObject("employee_id", UUID.class),
                result.getObject("effective_from", LocalDate.class),
                result.getObject("id", UUID.class),
                result.getString("country_code"),
                LocationRepository.workingDays(result)));
  }

  /** {@code workingDays} is null where the company's working week applies. */
  public record Period(
      UUID employeeId,
      LocalDate from,
      UUID locationId,
      String countryCode,
      List<DayOfWeek> workingDays) {}
}

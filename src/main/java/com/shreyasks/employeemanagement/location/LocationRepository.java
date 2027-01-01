package com.shreyasks.employeemanagement.location;

import com.shreyasks.employeemanagement.exception.ApiErrorCode;
import com.shreyasks.employeemanagement.exception.DomainErrors;
import java.sql.Array;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.DayOfWeek;
import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class LocationRepository {

  private static final String COLUMNS =
      "id, country_code, name, working_days, created_at, updated_at";

  private static final RowMapper<Location> MAPPER =
      (result, row) ->
          new Location(
              result.getObject("id", UUID.class),
              result.getString("country_code"),
              result.getString("name"),
              workingDays(result),
              result.getObject("created_at", OffsetDateTime.class).toInstant(),
              result.getObject("updated_at", OffsetDateTime.class).toInstant());

  private final NamedParameterJdbcTemplate jdbc;

  List<Location> list() {
    return jdbc.query(
        "SELECT " + COLUMNS + " FROM locations ORDER BY country_code, lower(name)",
        Map.of(),
        MAPPER);
  }

  public boolean exists(UUID id) {
    return Boolean.TRUE.equals(
        jdbc.queryForObject(
            "SELECT EXISTS (SELECT 1 FROM locations WHERE id = :id)",
            Map.of("id", id),
            Boolean.class));
  }

  Location create(String countryCode, String name, List<DayOfWeek> workingDays) {
    try {
      return jdbc.queryForObject(
          "INSERT INTO locations (country_code, name, working_days) "
              + "VALUES (:country, :name, string_to_array(:days, ',')) RETURNING "
              + COLUMNS,
          parameters(countryCode, name, workingDays),
          MAPPER);
    } catch (DuplicateKeyException error) {
      throw DomainErrors.of(ApiErrorCode.LOCATION_CONFLICT);
    }
  }

  Location update(UUID id, String countryCode, String name, List<DayOfWeek> workingDays) {
    try {
      return jdbc
          .query(
              "UPDATE locations SET country_code = :country, name = :name, "
                  + "working_days = string_to_array(:days, ','), updated_at = now() "
                  + "WHERE id = :id RETURNING "
                  + COLUMNS,
              parameters(countryCode, name, workingDays).addValue("id", id),
              MAPPER)
          .stream()
          .findFirst()
          .orElseThrow(() -> DomainErrors.of(ApiErrorCode.LOCATION_NOT_FOUND));
    } catch (DuplicateKeyException error) {
      throw DomainErrors.of(ApiErrorCode.LOCATION_CONFLICT);
    }
  }

  void delete(UUID id) {
    try {
      if (jdbc.update("DELETE FROM locations WHERE id = :id", Map.of("id", id)) == 0) {
        throw DomainErrors.of(ApiErrorCode.LOCATION_NOT_FOUND);
      }
    } catch (DataIntegrityViolationException error) {
      throw DomainErrors.of(ApiErrorCode.LOCATION_IN_USE);
    }
  }

  private static MapSqlParameterSource parameters(
      String countryCode, String name, List<DayOfWeek> workingDays) {
    String days =
        workingDays == null
            ? null
            : String.join(",", workingDays.stream().map(DayOfWeek::name).toList());
    return new MapSqlParameterSource("country", countryCode)
        .addValue("name", name)
        .addValue("days", days, java.sql.Types.VARCHAR);
  }

  /** Null where the location follows the company's working week. */
  static List<DayOfWeek> workingDays(ResultSet result) throws SQLException {
    Array days = result.getArray("working_days");
    return days == null
        ? null
        : Arrays.stream((String[]) days.getArray()).map(DayOfWeek::valueOf).toList();
  }
}
